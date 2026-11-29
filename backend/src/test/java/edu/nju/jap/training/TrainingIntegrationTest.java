package edu.nju.jap.training;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:mingfa_verify;MODE=MySQL;DATABASE_TO_UPPER=false;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.task.scheduling.enabled=false"
})
class TrainingIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void fullLawSchoolCasesAndDiagnosticLoopWorkEndToEnd() throws Exception {
        // 1. Login as student annotator1
        MvcResult loginRes = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"annotator1\",\"password\":\"123456\",\"rememberMe\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andReturn();

        JsonNode loginJson = objectMapper.readTree(loginRes.getResponse().getContentAsString());
        String token = loginJson.path("data").path("token").asText();
        assertThat(token).isNotBlank();

        // 2. Dashboard returns all 8 authentic NJU Law School cases, seeded tasks, and V1->V2 attempts
        MvcResult dashRes = mockMvc.perform(get("/api/training/dashboard")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.cases.length()").value(8))
                .andExpect(jsonPath("$.data.tasks.length()").value(4))
                .andReturn();

        JsonNode dashData = objectMapper.readTree(dashRes.getResponse().getContentAsString()).path("data");
        assertThat(dashData.path("capabilityProfile").path("attemptCount").asInt()).isGreaterThanOrEqualTo(2);

        // 3. Load CASE-03 in XRAY mode to get gold propositions/relations, then submit a test attempt with 1 deliberate confusion
        MvcResult case3Res = mockMvc.perform(get("/api/training/cases/CASE-03")
                        .param("mode", "XRAY")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.propositions.length()").value(10))
                .andExpect(jsonPath("$.data.relations.length()").value(9))
                .andReturn();

        JsonNode case3Data = objectMapper.readTree(case3Res.getResponse().getContentAsString()).path("data");
        String submitJson = objectMapper.writeValueAsString(java.util.Map.of(
                "caseCode", "CASE-03",
                "trainingMode", "FULL_GRAPH",
                "propositions", objectMapper.convertValue(case3Data.path("propositions"), java.util.List.class),
                "relations", objectMapper.convertValue(case3Data.path("relations"), java.util.List.class),
                "reflectionNote", "测试全命中提交"
        ));

        mockMvc.perform(post("/api/training/attempts")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(submitJson))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalScore").value(100))
                .andExpect(jsonPath("$.data.diffReport.propStats.correct").value(10))
                .andExpect(jsonPath("$.data.diffReport.relStats.correct").value(9));

        // 4. Verify preserved collaborative peer-debate annotation tasks still work
        mockMvc.perform(get("/api/tasks/my")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.list.length()").value(1));
    }
}
