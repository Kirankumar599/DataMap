package com.datamap.v1;

import com.datamap.v1.filter.V1HeadersFilter;
import com.datamap.v1.storage.SessionStore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@ActiveProfiles("test")
class V1Phase1To3IntegrationTest {

    @Autowired
    private WebApplicationContext wac;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private SessionStore sessionStore;

    @Autowired
    private V1HeadersFilter v1HeadersFilter;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(wac)
            .addFilters(v1HeadersFilter)
            .build();
    }

    @Test
    @DisplayName("System /health, /config, session lifecycle, and SESSION_GONE work per Contract v1.0")
    void testSystemAndSessionLifecycle() throws Exception {
        mockMvc.perform(get("/api/v1/health"))
            .andExpect(status().isOk())
            .andExpect(header().exists("X-Request-Id"))
            .andExpect(header().string("Cache-Control", "no-store"))
            .andExpect(jsonPath("$.status").value("UP"))
            .andExpect(jsonPath("$.ruleset_version").exists())
            .andExpect(jsonPath("$.persistence").value("ENABLED"));

        mockMvc.perform(get("/api/v1/config"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.limits.max_files").value(3))
            .andExpect(jsonPath("$.limits.max_file_bytes").value(10485760))
            .andExpect(jsonPath("$.presets[1].k").value(5))
            .andExpect(jsonPath("$.persistence.never_stores[0]").value("cell_values"));

        MvcResult created = mockMvc.perform(post("/api/v1/sessions"))
            .andExpect(status().isCreated())
            .andExpect(header().exists("Location"))
            .andExpect(header().exists("X-Session-Expires-At"))
            .andExpect(jsonPath("$.state").value("CREATED"))
            .andReturn();

        String sid = objectMapper.readTree(created.getResponse().getContentAsString())
            .get("session_id").asText();

        // Calling /scan before /files must return 409 STATE_CONFLICT
        mockMvc.perform(post("/api/v1/sessions/" + sid + "/scan"))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("STATE_CONFLICT"))
            .andExpect(jsonPath("$.details.required_state").value("UPLOADED"))
            .andExpect(jsonPath("$.details.current_state").value("CREATED"));

        mockMvc.perform(get("/api/v1/sessions/" + sid))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.next_step").value("UPLOAD_FILES"));

        mockMvc.perform(delete("/api/v1/sessions/" + sid))
            .andExpect(status().isNoContent());

        // Second delete or access returns 404 SESSION_GONE
        mockMvc.perform(delete("/api/v1/sessions/" + sid))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.code").value("SESSION_GONE"));
    }

    @Test
    @DisplayName("3-file upload and 26-column scan reproduce Section 12 golden detection results")
    void testGoldenThreeFileUploadAndScan() throws Exception {
        Path samplesDir = resolveSamplesDir();
        byte[] admBytes = Files.readAllBytes(samplesDir.resolve("admissions.csv"));
        byte[] schBytes = Files.readAllBytes(samplesDir.resolve("scholarships.csv"));
        byte[] plcBytes = Files.readAllBytes(samplesDir.resolve("placements.csv"));

        MvcResult created = mockMvc.perform(post("/api/v1/sessions")).andReturn();
        String sid = objectMapper.readTree(created.getResponse().getContentAsString())
            .get("session_id").asText();

        MockMultipartFile f1 = new MockMultipartFile("files", "admissions.csv", "text/csv", admBytes);
        MockMultipartFile f2 = new MockMultipartFile("files", "scholarships.csv", "text/csv", schBytes);
        MockMultipartFile f3 = new MockMultipartFile("files", "placements.csv", "text/csv", plcBytes);

        mockMvc.perform(multipart("/api/v1/sessions/" + sid + "/files")
                .file(f1).file(f2).file(f3))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.state").value("UPLOADED"))
            .andExpect(jsonPath("$.downstream_cleared").value(false))
            .andExpect(jsonPath("$.files.length()").value(3))
            .andExpect(jsonPath("$.files[0].file_id").value("f1"))
            .andExpect(jsonPath("$.files[0].row_count").value(400))
            .andExpect(jsonPath("$.files[1].file_id").value("f2"))
            .andExpect(jsonPath("$.files[1].row_count").value(240))
            .andExpect(jsonPath("$.files[2].file_id").value("f3"))
            .andExpect(jsonPath("$.files[2].row_count").value(120));

        // 4th file rejected with 400 TOO_MANY_FILES
        MockMultipartFile extra = new MockMultipartFile("files", "extra.csv", "text/csv", "a\n1\n".getBytes(StandardCharsets.UTF_8));
        mockMvc.perform(multipart("/api/v1/sessions/" + sid + "/files").file(extra))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("TOO_MANY_FILES"));

        // Scan all 3 files
        MvcResult scanRes = mockMvc.perform(post("/api/v1/sessions/" + sid + "/scan"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.state").value("SCANNED"))
            .andExpect(jsonPath("$.summary.files").value(3))
            .andExpect(jsonPath("$.summary.columns_scanned").value(26))
            .andExpect(jsonPath("$.findings.length()").value(26))
            .andReturn();

        JsonNode root = objectMapper.readTree(scanRes.getResponse().getContentAsString());
        assertThat(root.get("duration_ms").asLong()).isLessThan(3000L);

        JsonNode findings = root.get("findings");
        JsonNode refId = findCol(findings, "f1", "ref_id");
        assertThat(refId.get("flagged").asBoolean()).isTrue();
        assertThat(refId.get("label").asText()).isEqualTo("aadhaar");
        assertThat(refId.get("confidence").asText()).isEqualTo("medium");

        JsonNode appNo = findCol(findings, "f1", "application_no");
        assertThat(appNo.get("flagged").asBoolean()).isFalse();
        assertThat(appNo.get("reasons").get(0).asText()).isEqualTo("verhoeff_fail");

        JsonNode seatNo = findCol(findings, "f3", "exam_seat_no");
        assertThat(seatNo.get("flagged").asBoolean()).isFalse();
        assertThat(seatNo.get("reasons").get(0).asText()).isEqualTo("phone_rule_not_met");

        JsonNode remarks = findCol(findings, "f2", "remarks");
        assertThat(remarks.get("flagged").asBoolean()).isTrue();
        assertThat(remarks.get("label").asText()).isEqualTo("free_text");
        assertThat(remarks.get("hit_counts").get("phone").asInt()).isEqualTo(8);
        assertThat(remarks.get("hit_counts").get("email").asInt()).isEqualTo(3);
        assertThat(remarks.get("masked_sample").isNull()).isTrue();

        JsonNode scheme = findCol(findings, "f2", "scheme");
        assertThat(scheme.get("clues").get(0).get("type").asText()).isEqualTo("implies_social_category");

        JsonNode panNo = findCol(findings, "f3", "pan_no");
        assertThat(panNo.get("clues").get(0).get("type").asText()).isEqualTo("pan_holder_and_initial");

        // Deleting a file after SCANNED clears downstream and resets state to UPLOADED
        mockMvc.perform(delete("/api/v1/sessions/" + sid + "/files/f3"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.state").value("UPLOADED"))
            .andExpect(jsonPath("$.downstream_cleared").value(true))
            .andExpect(jsonPath("$.files.length()").value(2));

        // Expired session returns SESSION_GONE
        sessionStore.expireImmediatelyForTest(sid);
        mockMvc.perform(get("/api/v1/sessions/" + sid))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.code").value("SESSION_GONE"));
    }

    @Test
    @DisplayName("Upload validation rejects unsupported types and blank headers get deterministic warnings")
    void testUploadValidationAndWarnings() throws Exception {
        MvcResult created = mockMvc.perform(post("/api/v1/sessions")).andReturn();
        String sid = objectMapper.readTree(created.getResponse().getContentAsString())
            .get("session_id").asText();

        MockMultipartFile badType = new MockMultipartFile(
            "files", "notes.pdf", "application/pdf", "%PDF-1.4 fake".getBytes(StandardCharsets.UTF_8)
        );
        mockMvc.perform(multipart("/api/v1/sessions/" + sid + "/files").file(badType))
            .andExpect(status().isUnsupportedMediaType())
            .andExpect(jsonPath("$.code").value("FILE_TYPE_UNSUPPORTED"));

        MockMultipartFile blankHeaderCsv = new MockMultipartFile(
            "files", "test.csv", "text/csv", "usn,,dept\n1VV24ME001,x,ME\n".getBytes(StandardCharsets.UTF_8)
        );
        mockMvc.perform(multipart("/api/v1/sessions/" + sid + "/files").file(blankHeaderCsv))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.files[0].columns[1].name").value("col_2"))
            .andExpect(jsonPath("$.files[0].columns[1].original_name").value(""))
            .andExpect(jsonPath("$.files[0].warnings[0].code").value("HEADER_RENAMED"));
    }

    private JsonNode findCol(JsonNode findings, String fileId, String column) {
        for (JsonNode n : findings) {
            if (fileId.equals(n.get("file_id").asText()) && column.equals(n.get("column").asText())) {
                return n;
            }
        }
        throw new AssertionError("Missing finding for " + fileId + "." + column);
    }

    private Path resolveSamplesDir() {
        Path p1 = Path.of("samples");
        if (Files.exists(p1.resolve("admissions.csv"))) {
            return p1;
        }
        Path p2 = Path.of("..", "..", "samples");
        if (Files.exists(p2.resolve("admissions.csv"))) {
            return p2;
        }
        return Path.of("..", "samples");
    }
}
