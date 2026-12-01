package com.datamap.v1;

import com.datamap.v1.filter.V1HeadersFilter;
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

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@ActiveProfiles("test")
class V1Phase4IntegrationTest {

    @Autowired
    private WebApplicationContext wac;

    @Autowired
    private ObjectMapper objectMapper;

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
    @DisplayName("Linkage, risk metrics, risk/rows, and Replay 400->70->24->4->1 match Section 12 golden numbers")
    void testLinkageRiskAndReplayGoldenFlow() throws Exception {
        Path samplesDir = resolveSamplesDir();
        byte[] admBytes = Files.readAllBytes(samplesDir.resolve("admissions.csv"));
        byte[] schBytes = Files.readAllBytes(samplesDir.resolve("scholarships.csv"));
        byte[] plcBytes = Files.readAllBytes(samplesDir.resolve("placements.csv"));
        JsonNode gt = objectMapper.readTree(Files.readString(samplesDir.resolve("ground_truth.json")));
        String t1RowRef = gt.get("t1_target").get("admissions_row_ref").asText();

        String sid = objectMapper.readTree(
            mockMvc.perform(post("/api/v1/sessions")).andReturn().getResponse().getContentAsString()
        ).get("session_id").asText();

        // Calling /link before /scan returns 409 STATE_CONFLICT
        mockMvc.perform(post("/api/v1/sessions/" + sid + "/link"))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("STATE_CONFLICT"));

        mockMvc.perform(multipart("/api/v1/sessions/" + sid + "/files")
                .file(new MockMultipartFile("files", "admissions.csv", "text/csv", admBytes))
                .file(new MockMultipartFile("files", "scholarships.csv", "text/csv", schBytes))
                .file(new MockMultipartFile("files", "placements.csv", "text/csv", plcBytes)))
            .andExpect(status().isCreated());

        mockMvc.perform(post("/api/v1/sessions/" + sid + "/scan")).andExpect(status().isOk());

        MvcResult linkRes = mockMvc.perform(post("/api/v1/sessions/" + sid + "/link"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.state").value("LINKED"))
            .andExpect(jsonPath("$.base_file_id").value("f1"))
            .andReturn();

        JsonNode linkJson = objectMapper.readTree(linkRes.getResponse().getContentAsString());
        JsonNode joinKeys = linkJson.get("join_keys");

        JsonNode usnF2 = findJoinKey(joinKeys, "f2", "usn", "f1", "usn");
        assertThat(usnF2.get("coverage_a_in_b").asDouble()).isEqualTo(1.0);
        assertThat(usnF2.get("coverage_b_in_a").asDouble()).isEqualTo(0.6);
        assertThat(usnF2.get("counts").get("a_values").asInt()).isEqualTo(240);
        assertThat(usnF2.get("counts").get("a_in_b").asInt()).isEqualTo(240);
        assertThat(usnF2.get("needs_review").asBoolean()).isFalse();

        JsonNode usnF3 = findJoinKey(joinKeys, "f3", "usn", "f1", "usn");
        assertThat(usnF3.get("coverage_a_in_b").asDouble()).isEqualTo(1.0);
        assertThat(usnF3.get("coverage_b_in_a").asDouble()).isEqualTo(0.3);
        assertThat(usnF3.get("counts").get("a_values").asInt()).isEqualTo(120);

        JsonNode contactLink = findJoinKey(joinKeys, "f3", "contact_no", "f1", "mobile");
        assertThat(contactLink.get("coverage_a_in_b").asDouble()).isEqualTo(0.8);
        assertThat(contactLink.get("coverage_b_in_a").asDouble()).isEqualTo(0.24);
        assertThat(contactLink.get("counts").get("a_in_b").asInt()).isEqualTo(96);
        assertThat(contactLink.get("counts").get("a_values").asInt()).isEqualTo(120);
        assertThat(contactLink.get("counts").get("b_values").asInt()).isEqualTo(400);
        assertThat(contactLink.get("needs_review").asBoolean()).isTrue();

        // Check f2 risk metrics (unique rows >= 20, k == 1, BT size 6 in small_groups)
        JsonNode f2Risk = findRiskScope(linkJson.get("risk").get("results"), "f2");
        assertThat(f2Risk.get("unique_rows").asInt()).isGreaterThanOrEqualTo(20);
        assertThat(f2Risk.get("k").asInt()).isEqualTo(1);
        boolean hasBt6 = false;
        for (JsonNode sg : f2Risk.get("small_groups")) {
            if ("BT".equals(sg.get("values").get("department").asText()) && sg.get("size").asInt() == 6) {
                hasBt6 = true;
            }
        }
        assertThat(hasBt6).isTrue();

        // Check GET /risk/rows
        mockMvc.perform(get("/api/v1/sessions/" + sid + "/risk/rows?file_id=f2&limit=5"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.file_id").value("f2"))
            .andExpect(jsonPath("$.rows.length()").value(5))
            .andExpect(jsonPath("$.rows[0].group_size").value(1));

        // Execute Replay on T1 -> 400 -> 70 -> 24 -> 4 -> 1
        String replayBody = """
            {
              "target": { "file_id": "f1", "row_ref": "%s" },
              "facts": ["department", "batch", "gender", "category"]
            }
            """.formatted(t1RowRef);

        mockMvc.perform(post("/api/v1/sessions/" + sid + "/replay")
                .contentType(MediaType.APPLICATION_JSON)
                .content(replayBody))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.final_pool_size").value(1))
            .andExpect(jsonPath("$.unique").value(true))
            .andExpect(jsonPath("$.steps[0].pool_size").value(400))
            .andExpect(jsonPath("$.steps[1].pool_size").value(70))
            .andExpect(jsonPath("$.steps[2].pool_size").value(24))
            .andExpect(jsonPath("$.steps[3].pool_size").value(4))
            .andExpect(jsonPath("$.steps[4].pool_size").value(1))
            .andExpect(jsonPath("$.disclaimer").isNotEmpty());

        // Cross-file Replay using f2.scheme
        String crossBody = """
            {
              "target": { "file_id": "f1", "row_ref": "%s" },
              "facts": ["department", "f2.scheme"]
            }
            """.formatted(t1RowRef);
        mockMvc.perform(post("/api/v1/sessions/" + sid + "/replay")
                .contentType(MediaType.APPLICATION_JSON)
                .content(crossBody))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.steps[2].fact").value("f2.scheme"));

        // Invalid Replay fact (direct identifier) returns 422 REPLAY_FACT_INVALID
        String badFactBody = """
            {
              "target": { "file_id": "f1", "row_ref": "%s" },
              "facts": ["mobile"]
            }
            """.formatted(t1RowRef);
        mockMvc.perform(post("/api/v1/sessions/" + sid + "/replay")
                .contentType(MediaType.APPLICATION_JSON)
                .content(badFactBody))
            .andExpect(status().isUnprocessableEntity())
            .andExpect(jsonPath("$.code").value("REPLAY_FACT_INVALID"))
            .andExpect(jsonPath("$.details.reason").value("NOT_QUASI_IDENTIFIER"));
    }

    @Test
    @DisplayName("Single-file session links with empty join_keys and rejects Replay with REPLAY_REQUIRES_MULTIPLE_FILES")
    void testSingleFileLinkAndReplayRejection() throws Exception {
        String sid = objectMapper.readTree(
            mockMvc.perform(post("/api/v1/sessions")).andReturn().getResponse().getContentAsString()
        ).get("session_id").asText();

        String csv = "usn,department,batch\n1VV24ME001,ME,2024\n1VV24CS002,CS,2024\n";
        mockMvc.perform(multipart("/api/v1/sessions/" + sid + "/files")
                .file(new MockMultipartFile("files", "one.csv", "text/csv", csv.getBytes(StandardCharsets.UTF_8))))
            .andExpect(status().isCreated());

        mockMvc.perform(post("/api/v1/sessions/" + sid + "/scan")).andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/sessions/" + sid + "/link"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.join_keys.length()").value(0));

        mockMvc.perform(post("/api/v1/sessions/" + sid + "/replay")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"target\":{\"file_id\":\"f1\",\"row_ref\":\"r_0\"},\"facts\":[\"department\"]}"))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("STATE_CONFLICT"))
            .andExpect(jsonPath("$.details.reason").value("REPLAY_REQUIRES_MULTIPLE_FILES"));
    }

    private JsonNode findJoinKey(JsonNode joinKeys, String fileA, String colA, String fileB, String colB) {
        for (JsonNode jk : joinKeys) {
            if (fileA.equals(jk.get("file_a").asText())
                && colA.equals(jk.get("col_a").asText())
                && fileB.equals(jk.get("file_b").asText())
                && colB.equals(jk.get("col_b").asText())) {
                return jk;
            }
        }
        throw new AssertionError("Join key not found: " + fileA + "." + colA + " -> " + fileB + "." + colB);
    }

    private JsonNode findRiskScope(JsonNode results, String fileId) {
        for (JsonNode r : results) {
            if ("file".equals(r.get("scope").asText()) && fileId.equals(r.get("file_id").asText())) {
                return r;
            }
        }
        throw new AssertionError("Risk scope not found for " + fileId);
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
