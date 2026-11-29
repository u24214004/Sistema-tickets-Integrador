package pe.edu.utp.tickets;

import java.util.Map;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AssignmentApiTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper json;

    @Test
    void internalUserAssignsTicketAndConsultantSeesItInOwnQueue() throws Exception {
        String team = login("equipo@demo.local");
        long consultantId = agentId(team, "Lucía Ramos");
        long ticketId = createTicket(login("cliente@demo.local"));

        mvc.perform(put("/api/tickets/" + ticketId + "/assignee")
                        .header("Authorization", "Bearer " + team)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"assigneeId\":" + consultantId + "}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.assigneeId").value(consultantId))
                .andExpect(jsonPath("$.assigneeName").value("Lucía Ramos"));

        var mine = mvc.perform(get("/api/tickets?assignee=me&size=50")
                        .header("Authorization", "Bearer " + login("consultor@demo.local")))
                .andExpect(status().isOk())
                .andReturn();
        var ids = json.readTree(mine.getResponse().getContentAsString()).get("content")
                .findValues("id").stream().map(JsonNode::asLong).toList();
        assertThat(ids).contains(ticketId);

        var unassigned = mvc.perform(get("/api/tickets?assignee=none&size=50")
                        .header("Authorization", "Bearer " + team))
                .andExpect(status().isOk())
                .andReturn();
        var unassignedIds = json.readTree(unassigned.getResponse().getContentAsString()).get("content")
                .findValues("id").stream().map(JsonNode::asLong).toList();
        assertThat(unassignedIds).doesNotContain(ticketId);
    }

    @Test
    void internalUserCanUnassignTicket() throws Exception {
        String team = login("equipo@demo.local");
        long ticketId = createTicket(login("cliente@demo.local"));
        assign(team, ticketId, "{\"assigneeId\":" + agentId(team, "Lucía Ramos") + "}");

        mvc.perform(put("/api/tickets/" + ticketId + "/assignee")
                        .header("Authorization", "Bearer " + team)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"assigneeId\":null}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.assigneeId").doesNotExist());
    }

    @Test
    void clientCannotAssignTicketsNorListAgents() throws Exception {
        String client = login("cliente@demo.local");
        long ticketId = createTicket(client);

        mvc.perform(put("/api/tickets/" + ticketId + "/assignee")
                        .header("Authorization", "Bearer " + client)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"assigneeId\":1}"))
                .andExpect(status().isForbidden());

        mvc.perform(get("/api/users/agents").header("Authorization", "Bearer " + client))
                .andExpect(status().isForbidden());
    }

    @Test
    void clientUserCannotBeResponsible() throws Exception {
        String team = login("equipo@demo.local");
        String client = login("cliente@demo.local");
        long ticketId = createTicket(client);
        long clientId = json.readTree(loginBody("cliente@demo.local")).get("user").get("id").asLong();

        mvc.perform(put("/api/tickets/" + ticketId + "/assignee")
                        .header("Authorization", "Bearer " + team)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"assigneeId\":" + clientId + "}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void historyListsCreationAssignmentStatusChangeAndEditionInOrder() throws Exception {
        String team = login("equipo@demo.local");
        String client = login("cliente@demo.local");
        long ticketId = createTicket(client);
        assign(team, ticketId, "{\"assigneeId\":" + agentId(team, "Lucía Ramos") + "}");

        mvc.perform(put("/api/tickets/" + ticketId)
                        .header("Authorization", "Bearer " + team)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Asignación\",\"description\":\"Prueba de asignación\","
                                + "\"severity\":\"MEDIA\",\"status\":\"EN_PROCESO\",\"companyId\":1}"))
                .andExpect(status().isOk());

        mvc.perform(put("/api/tickets/" + ticketId)
                        .header("Authorization", "Bearer " + client)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Asignación corregida\",\"description\":\"Prueba de asignación\","
                                + "\"severity\":\"MEDIA\",\"status\":\"EN_PROCESO\"}"))
                .andExpect(status().isOk());

        mvc.perform(get("/api/tickets/" + ticketId + "/events").header("Authorization", "Bearer " + client))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(4))
                .andExpect(jsonPath("$[0].action").value("CREACION"))
                .andExpect(jsonPath("$[0].actorName").value("Valeria Mendoza"))
                .andExpect(jsonPath("$[1].action").value("ASIGNACION"))
                .andExpect(jsonPath("$[1].detail").value("Lucía Ramos"))
                .andExpect(jsonPath("$[2].action").value("CAMBIO_ESTADO"))
                .andExpect(jsonPath("$[2].detail").value("ABIERTO -> EN_PROCESO"))
                .andExpect(jsonPath("$[3].action").value("EDICION"))
                .andExpect(jsonPath("$[3].detail").value("asunto"));
    }

    @Test
    void historyOfAnotherCompanyTicketIsNotFound() throws Exception {
        long ticketId = createTicket(login("cliente@demo.local"));

        mvc.perform(get("/api/tickets/" + ticketId + "/events")
                        .header("Authorization", "Bearer " + login("otrocliente@demo.local")))
                .andExpect(status().isNotFound());
    }

    @Test
    void invalidAssigneeFilterIsRejected() throws Exception {
        mvc.perform(get("/api/tickets?assignee=otro")
                        .header("Authorization", "Bearer " + login("equipo@demo.local")))
                .andExpect(status().isBadRequest());
    }

    private void assign(String token, long ticketId, String body) throws Exception {
        mvc.perform(put("/api/tickets/" + ticketId + "/assignee")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk());
    }

    private long agentId(String token, String name) throws Exception {
        var result = mvc.perform(get("/api/users/agents").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn();
        for (JsonNode agent : json.readTree(result.getResponse().getContentAsString())) {
            if (agent.get("name").asText().equals(name)) {
                return agent.get("id").asLong();
            }
        }
        throw new AssertionError("No existe el agente " + name);
    }

    private long createTicket(String token) throws Exception {
        var result = mvc.perform(post("/api/tickets")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Asignación\",\"description\":\"Prueba de asignación\",\"severity\":\"MEDIA\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        return json.readTree(result.getResponse().getContentAsString()).get("id").asLong();
    }

    private String login(String email) throws Exception {
        return json.readTree(loginBody(email)).get("token").asText();
    }

    private String loginBody(String email) throws Exception {
        String body = json.writeValueAsString(Map.of("email", email, "password", "Demo2026!"));
        return mvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
    }
}
