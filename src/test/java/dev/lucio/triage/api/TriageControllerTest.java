package dev.lucio.triage.api;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class TriageControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void triageEndpointReturnsClassificationWithCitations() throws Exception {
        mockMvc.perform(post("/api/v1/tickets/triage")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"subject":"Esqueci minha senha",
                                 "body":"Não consigo entrar na conta, como redefino a senha?",
                                 "requesterEmail":"user@example.com"}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.category").value("ACCESS"))
                .andExpect(jsonPath("$.citations[0]").value("kb-acesso-senha"))
                .andExpect(jsonPath("$.provider").value("mock"));
    }

    @Test
    void validationRejectsBlankBody() throws Exception {
        mockMvc.perform(post("/api/v1/tickets/triage")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"subject\":\"x\",\"body\":\"\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void healthEndpointIsUp() throws Exception {
        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
    }

    @Test
    void evaluationEndpointRuns() throws Exception {
        mockMvc.perform(post("/api/v1/evaluations/run"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalCases").value(12));
    }
}
