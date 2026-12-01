package com.datamap.v1;

import com.datamap.v1.filter.V1HeadersFilter;
import com.datamap.v1.persistence.ReleaseReceiptEntity;
import com.datamap.v1.persistence.ReleaseReceiptJpaRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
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
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@ActiveProfiles("test")
class V1Phase5IntegrationTest {

    @Autowired
    private WebApplicationContext wac;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private V1HeadersFilter v1HeadersFilter;

    @Autowired
    private ReleaseReceiptJpaRepository receiptJpaRepository;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        receiptJpaRepository.deleteAll();
        mockMvc = MockMvcBuilders.webAppContextSetup(wac)
            .addFilters(v1HeadersFilter)
            .build();
    }

    @Test
    @DisplayName("Full Purpose Lock -> Export -> Post-Release Verify -> Download -> Receipt -> Persisted Receipt flow")
    void testPurposeExportVerifyAndReceiptGoldenFlow() throws Exception {
        Path samplesDir = resolveSamplesDir();
        byte[] admBytes = Files.readAllBytes(samplesDir.resolve("admissions.csv"));
        byte[] schBytes = Files.readAllBytes(samplesDir.resolve("scholarships.csv"));
        byte[] plcBytes = Files.readAllBytes(samplesDir.resolve("placements.csv"));

        String sid = objectMapper.readTree(
            mockMvc.perform(post("/api/v1/sessions")).andReturn().getResponse().getContentAsString()
        ).get("session_id").asText();

        mockMvc.perform(multipart("/api/v1/sessions/" + sid + "/files")
                .file(new MockMultipartFile("files", "admissions.csv", "text/csv", admBytes))
                .file(new MockMultipartFile("files", "scholarships.csv", "text/csv", schBytes))
                .file(new MockMultipartFile("files", "placements.csv", "text/csv", plcBytes)))
            .andExpect(status().isCreated());

        mockMvc.perform(post("/api/v1/sessions/" + sid + "/scan")).andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/sessions/" + sid + "/link")).andExpect(status().isOk());

        // Reject personal data inside purpose_text
        String badPurpose = """
            {
              "file_id": "f2",
              "recipient_type": "external_research",
              "purpose_text": "Send report to ravi@example.com or 9876543210",
              "needed_fields": ["department", "scheme", "amount_inr"]
            }
            """;
        mockMvc.perform(put("/api/v1/sessions/" + sid + "/purpose")
                .contentType(MediaType.APPLICATION_JSON)
                .content(badPurpose))
            .andExpect(status().isUnprocessableEntity())
            .andExpect(jsonPath("$.code").value("PURPOSE_INVALID"))
            .andExpect(jsonPath("$.details.reason").value("PERSONAL_DATA_IN_PURPOSE"));

        // Valid Purpose Lock
        String purposeBody = """
            {
              "file_id": "f2",
              "recipient_type": "external_research",
              "purpose_text": "Scholarship amount distribution by department for the research body",
              "needed_fields": ["department", "scheme", "amount_inr"]
            }
            """;
        MvcResult purposeRes = mockMvc.perform(put("/api/v1/sessions/" + sid + "/purpose")
                .contentType(MediaType.APPLICATION_JSON)
                .content(purposeBody))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.state").value("PURPOSE_SET"))
            .andExpect(jsonPath("$.k_threshold").value(5))
            .andExpect(jsonPath("$.verdict").value("NEEDS_CHANGES"))
            .andReturn();

        JsonNode purposeJson = objectMapper.readTree(purposeRes.getResponse().getContentAsString());
        assertThat(purposeJson.get("before_metrics").get("direct_identifier_columns").asInt()).isEqualTo(2);
        assertThat(purposeJson.get("before_metrics").get("retained_join_keys").asInt()).isEqualTo(1);
        assertThat(purposeJson.get("before_metrics").get("rows_unique_on_declared_set").asInt()).isGreaterThanOrEqualTo(20);

        // Reject reserved operations (tokenize, suppress_rows) and kept identifier
        String badPlan = """
            {
              "transforms": [
                { "column": "usn", "op": "keep", "params": {} }
              ],
              "format": "csv"
            }
            """;
        mockMvc.perform(post("/api/v1/sessions/" + sid + "/exports")
                .contentType(MediaType.APPLICATION_JSON)
                .content(badPlan))
            .andExpect(status().isUnprocessableEntity())
            .andExpect(jsonPath("$.code").value("PLAN_INVALID"))
            .andExpect(jsonPath("$.details.reason").value("IDENTIFIER_MUST_BE_DROPPED_OR_MASKED"));

        String reservedOpPlan = """
            {
              "transforms": [
                { "column": "usn", "op": "tokenize", "params": {} }
              ],
              "format": "csv"
            }
            """;
        mockMvc.perform(post("/api/v1/sessions/" + sid + "/exports")
                .contentType(MediaType.APPLICATION_JSON)
                .content(reservedOpPlan))
            .andExpect(status().isUnprocessableEntity())
            .andExpect(jsonPath("$.code").value("PLAN_INVALID"))
            .andExpect(jsonPath("$.details.reason").value("UNSUPPORTED_OP"));

        // Export using proposed safe plan (empty body) -> PASSED_TESTED_SCENARIOS
        MvcResult exportRes = mockMvc.perform(post("/api/v1/sessions/" + sid + "/exports")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}"))
            .andExpect(status().isCreated())
            .andExpect(header().exists("Location"))
            .andExpect(jsonPath("$.verdict").value("PASSED_TESTED_SCENARIOS"))
            .andExpect(jsonPath("$.after_metrics.direct_identifier_columns").value(0))
            .andExpect(jsonPath("$.after_metrics.retained_join_keys").value(0))
            .andExpect(jsonPath("$.after_metrics.rows_unique_on_declared_set").value(0))
            .andReturn();

        JsonNode exportJson = objectMapper.readTree(exportRes.getResponse().getContentAsString());
        String eid = exportJson.get("export_id").asText();
        String expectedSha = exportJson.get("sha256").asText();
        assertThat(exportJson.get("after_metrics").get("k").asInt()).isGreaterThanOrEqualTo(5);

        // Download CSV and verify SHA-256 + headers
        MvcResult dlRes = mockMvc.perform(get("/api/v1/sessions/" + sid + "/exports/" + eid + "/download"))
            .andExpect(status().isOk())
            .andExpect(header().string("X-Content-SHA256", expectedSha))
            .andExpect(header().string("X-DataMap-Verdict", "PASSED_TESTED_SCENARIOS"))
            .andReturn();
        byte[] downloaded = dlRes.getResponse().getContentAsByteArray();
        assertThat(sha256Hex(downloaded)).isEqualTo(expectedSha);

        // Fetch JSON & HTML receipts
        mockMvc.perform(get("/api/v1/sessions/" + sid + "/exports/" + eid + "/receipt?format=json"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.release_id").value(eid))
            .andExpect(jsonPath("$.source.unchanged_after_export").value(true))
            .andExpect(jsonPath("$.verdict").value("PASSED_TESTED_SCENARIOS"))
            .andExpect(jsonPath("$.tests_not_run.length()").value(3));

        MvcResult htmlRes = mockMvc.perform(get("/api/v1/sessions/" + sid + "/exports/" + eid + "/receipt?format=html"))
            .andExpect(status().isOk())
            .andExpect(header().string("Content-Security-Policy", "default-src 'none'; style-src 'unsafe-inline'"))
            .andReturn();
        assertThat(htmlRes.getResponse().getContentAsString()).doesNotContain("<script");

        // Second export with weak plan returns 201 NEEDS_CHANGES
        String weakPlan = """
            {
              "transforms": [
                { "column": "department", "op": "keep", "params": {} },
                { "column": "scheme", "op": "keep", "params": {} },
                { "column": "amount_inr", "op": "keep", "params": {} }
              ],
              "format": "csv"
            }
            """;
        mockMvc.perform(post("/api/v1/sessions/" + sid + "/exports")
                .contentType(MediaType.APPLICATION_JSON)
                .content(weakPlan))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.verdict").value("NEEDS_CHANGES"))
            .andExpect(jsonPath("$.failing_checks.length()").value(org.hamcrest.Matchers.greaterThan(0)));

        // Delete session -> persisted receipt still accessible at /api/v1/receipts/{release_id}
        mockMvc.perform(delete("/api/v1/sessions/" + sid)).andExpect(status().isNoContent());

        mockMvc.perform(get("/api/v1/receipts/" + eid))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.release_id").value(eid))
            .andExpect(jsonPath("$.verdict").value("PASSED_TESTED_SCENARIOS"));

        List<ReleaseReceiptEntity> persisted = receiptJpaRepository.findAll();
        assertThat(persisted).hasSize(2);
    }

    @Test
    @DisplayName("Formula injection (=1+1) is neutralized in export and P2 previews mask identifiers")
    void testFormulaNeutralizationAndPreviewMasking() throws Exception {
        String sid = objectMapper.readTree(
            mockMvc.perform(post("/api/v1/sessions")).andReturn().getResponse().getContentAsString()
        ).get("session_id").asText();

        String csv = "usn,department,scheme\n"
            + "1VV24ME001,=1+1,Merit\n"
            + "1VV24ME002,=1+1,Merit\n"
            + "1VV24ME003,=1+1,Merit\n"
            + "1VV24ME004,=1+1,Merit\n"
            + "1VV24ME005,=1+1,Merit\n";

        mockMvc.perform(multipart("/api/v1/sessions/" + sid + "/files")
                .file(new MockMultipartFile("files", "formula.csv", "text/csv", csv.getBytes(StandardCharsets.UTF_8))))
            .andExpect(status().isCreated());
        mockMvc.perform(post("/api/v1/sessions/" + sid + "/scan")).andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/sessions/" + sid + "/link")).andExpect(status().isOk());

        // P2 masked preview hides usn, shows department plain
        mockMvc.perform(get("/api/v1/sessions/" + sid + "/files/f1/preview?limit=5"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.columns[0].display").value("masked"))
            .andExpect(jsonPath("$.columns[1].display").value("plain"))
            .andExpect(jsonPath("$.rows[0].cells[0]").value(org.hamcrest.Matchers.not("1VV24ME001")))
            .andExpect(jsonPath("$.rows[0].cells[1]").value("=1+1"));

        String purposeBody = """
            {
              "file_id": "f1",
              "recipient_type": "external_research",
              "purpose_text": "Formula safety test",
              "needed_fields": ["department", "scheme"]
            }
            """;
        mockMvc.perform(put("/api/v1/sessions/" + sid + "/purpose")
                .contentType(MediaType.APPLICATION_JSON)
                .content(purposeBody))
            .andExpect(status().isOk());

        String planBody = """
            {
              "transforms": [
                { "column": "department", "op": "keep", "params": {} },
                { "column": "scheme", "op": "keep", "params": {} }
              ],
              "format": "csv"
            }
            """;
        MvcResult expRes = mockMvc.perform(post("/api/v1/sessions/" + sid + "/exports")
                .contentType(MediaType.APPLICATION_JSON)
                .content(planBody))
            .andExpect(status().isCreated())
            .andReturn();
        String eid = objectMapper.readTree(expRes.getResponse().getContentAsString()).get("export_id").asText();

        String exportedCsv = mockMvc.perform(get("/api/v1/sessions/" + sid + "/exports/" + eid + "/download"))
            .andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString();
        assertThat(exportedCsv).contains("'=1+1");
    }

    private String sha256Hex(byte[] bytes) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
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
