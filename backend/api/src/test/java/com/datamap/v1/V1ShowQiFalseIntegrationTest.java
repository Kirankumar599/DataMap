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

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "datamap.privacy.show-quasi-identifier-values=false")
@ActiveProfiles("test")
class V1ShowQiFalseIntegrationTest {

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
    @DisplayName("When show_quasi_identifier_values=false, QI labels/values are null and previews mask all columns")
    void testShowQuasiIdentifierValuesFalse() throws Exception {
        mockMvc.perform(get("/api/v1/config"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.show_quasi_identifier_values").value(false));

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

        MvcResult linkRes = mockMvc.perform(post("/api/v1/sessions/" + sid + "/link"))
            .andExpect(status().isOk())
            .andReturn();
        JsonNode linkNode = objectMapper.readTree(linkRes.getResponse().getContentAsString());
        for (JsonNode scopeResult : linkNode.get("risk").get("results")) {
            for (JsonNode sg : scopeResult.get("small_groups")) {
                assertThat(sg.get("values").isNull()).isTrue();
            }
        }

        MvcResult riskRowsRes = mockMvc.perform(get("/api/v1/sessions/" + sid + "/risk/rows?file_id=f2&limit=5"))
            .andExpect(status().isOk())
            .andReturn();
        JsonNode riskRowsNode = objectMapper.readTree(riskRowsRes.getResponse().getContentAsString());
        for (JsonNode r : riskRowsNode.get("rows")) {
            assertThat(r.get("values").isNull()).isTrue();
        }

        String replayBody = "{\"target\":{\"file_id\":\"f1\",\"row_ref\":\"r_85\"},\"facts\":[\"department\",\"batch\",\"gender\",\"category\"]}";
        MvcResult replayRes = mockMvc.perform(post("/api/v1/sessions/" + sid + "/replay")
                .contentType(MediaType.APPLICATION_JSON)
                .content(replayBody))
            .andExpect(status().isOk())
            .andReturn();
        JsonNode replayNode = objectMapper.readTree(replayRes.getResponse().getContentAsString());
        for (JsonNode step : replayNode.get("steps")) {
            assertThat(step.get("label").isNull()).isTrue();
        }

        MvcResult previewRes = mockMvc.perform(get("/api/v1/sessions/" + sid + "/files/f2/preview?limit=3"))
            .andExpect(status().isOk())
            .andReturn();
        JsonNode previewNode = objectMapper.readTree(previewRes.getResponse().getContentAsString());
        for (JsonNode col : previewNode.get("columns")) {
            assertThat(col.get("display").asText()).isEqualTo("masked");
        }
    }

    private Path resolveSamplesDir() {
        Path p = Path.of("samples");
        if (Files.exists(p)) return p;
        p = Path.of("../samples");
        if (Files.exists(p)) return p;
        return Path.of("../../samples");
    }
}
