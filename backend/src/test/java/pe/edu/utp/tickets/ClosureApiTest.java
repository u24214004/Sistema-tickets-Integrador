package pe.edu.utp.tickets;

import java.util.Map;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The client confirms the solution of a resolved ticket (CERRADO, final) or reports that it still fails. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ClosureApiTest {

    private static final String UPDATE = "{\"title\":\"Cierre\",\"description\":\"Detalle\","
            + "\"severity\":\"MEDIA\",\"status\":\"%s\",\"companyId\":1}";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper json;

    private String team;
    private String client;
    private long ticketId;

    @BeforeEach
    void setUp() throws Exception {
        team = login("equipo@demo.local");
        client = login("cliente@demo.local");
        ticketId = read(send(client, post("/api/tickets"),
                "{\"title\":\"Cierre\",\"description\":\"Detalle\",\"severity\":\"MEDIA\"}")
                .andExpect(status().isCreated())).get("id").asLong();
    }

    @Test
    void clientConfirmsSolutionAndTicketIsClosed() throws Exception {
        resolve();

        send(client, post("/api/tickets/" + ticketId + "/close"), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CERRADO"))
                .andExpect(jsonPath("$.closedByName").value("Valeria Mendoza"))
                .andExpect(jsonPath("$.closedAt").isNotEmpty());

        JsonNode history = read(send(team, get("/api/tickets/" + ticketId + "/events"), null));
        JsonNode last = history.get(history.size() - 1);
        assertThat(last.get("detail").asText()).isEqualTo("RESUELTO -> CERRADO");
        assertThat(last.get("actorName").asText()).isEqualTo("Valeria Mendoza");
    }

    @Test
    void closedTicketIsFinal() throws Exception {
        resolve();
        send(client, post("/api/tickets/" + ticketId + "/close"), null).andExpect(status().isOk());

        for (String target : new String[] {"ABIERTO", "EN_PROCESO", "EN_ESPERA", "RESUELTO"}) {
            send(team, put("/api/tickets/" + ticketId), UPDATE.formatted(target))
                    .andExpect(status().isConflict());
        }
        send(client, put("/api/tickets/" + ticketId),
                "{\"title\":\"Otro\",\"description\":\"Detalle\",\"severity\":\"MEDIA\",\"status\":\"CERRADO\"}")
                .andExpect(status().isConflict());
        send(client, post("/api/tickets/" + ticketId + "/close"), null).andExpect(status().isConflict());
        send(client, post("/api/tickets/" + ticketId + "/reopen"), "{\"reason\":\"Volvió a fallar\"}")
                .andExpect(status().isConflict());
        send(team, post("/api/tickets/" + ticketId + "/cancel"), null).andExpect(status().isConflict());
        send(team, put("/api/tickets/" + ticketId + "/assignee"), "{\"assigneeId\":null}")
                .andExpect(status().isConflict());

        send(client, get("/api/tickets/" + ticketId), null)
                .andExpect(jsonPath("$.status").value("CERRADO"));
    }

    @Test
    void clientReportsItStillFailsWithAReason() throws Exception {
        resolve();

        send(client, post("/api/tickets/" + ticketId + "/reopen"), "{\"reason\":\"   \"}")
                .andExpect(status().isBadRequest());
        send(client, post("/api/tickets/" + ticketId + "/reopen"), "{\"reason\":\"El reporte sigue sin cargar\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("EN_PROCESO"))
                .andExpect(jsonPath("$.closedByName").doesNotExist());

        JsonNode comments = read(send(team, get("/api/tickets/" + ticketId + "/comments"), null));
        JsonNode reason = comments.get(comments.size() - 1);
        assertThat(reason.get("body").asText()).isEqualTo("El reporte sigue sin cargar");
        assertThat(reason.get("internal").asBoolean()).isFalse();
        assertThat(read(send(team, get("/api/tickets/" + ticketId + "/events"), null)).findValuesAsText("detail"))
                .contains("RESUELTO -> EN_PROCESO");
    }

    @Test
    void onlyTheClientOfAResolvedTicketCanCloseOrReopenIt() throws Exception {
        send(client, post("/api/tickets/" + ticketId + "/close"), null).andExpect(status().isConflict());
        send(client, post("/api/tickets/" + ticketId + "/reopen"), "{\"reason\":\"x\"}")
                .andExpect(status().isConflict());

        resolve();
        send(team, post("/api/tickets/" + ticketId + "/close"), null).andExpect(status().isForbidden());
        send(team, post("/api/tickets/" + ticketId + "/reopen"), "{\"reason\":\"x\"}")
                .andExpect(status().isForbidden());
        send(login("otrocliente@demo.local"), post("/api/tickets/" + ticketId + "/close"), null)
                .andExpect(status().isNotFound());
        send(team, put("/api/tickets/" + ticketId), UPDATE.formatted("CERRADO"))
                .andExpect(status().isBadRequest());

        send(client, get("/api/tickets/" + ticketId), null)
                .andExpect(jsonPath("$.status").value("RESUELTO"));
    }

    @Test
    void closedTicketStillCountsAsResolvedAndNotAsActive() throws Exception {
        resolve();
        JsonNode summaryBefore = read(send(team, get("/api/tickets/summary"), null));
        JsonNode before = read(send(team, get("/api/dashboard"), null));

        send(client, post("/api/tickets/" + ticketId + "/close"), null).andExpect(status().isOk());

        JsonNode summaryAfter = read(send(team, get("/api/tickets/summary"), null));
        JsonNode after = read(send(team, get("/api/dashboard"), null));
        assertThat(summaryAfter.get("resolved").asLong()).isEqualTo(summaryBefore.get("resolved").asLong());
        assertThat(after.get("resolvedMeasured").asLong()).isEqualTo(before.get("resolvedMeasured").asLong());
        assertThat(after.get("unassignedOpen").asLong()).isEqualTo(before.get("unassignedOpen").asLong());
        assertThat(count(after.get("byStatus"), "CERRADO")).isEqualTo(count(before.get("byStatus"), "CERRADO") + 1);
    }

    private void resolve() throws Exception {
        send(team, put("/api/tickets/" + ticketId), UPDATE.formatted("RESUELTO")).andExpect(status().isOk());
    }

    private static long count(JsonNode counts, String key) {
        for (JsonNode c : counts) {
            if (c.get("key").asText().equals(key)) {
                return c.get("count").asLong();
            }
        }
        throw new AssertionError("No existe el conteo " + key);
    }

    private ResultActions send(String token, MockHttpServletRequestBuilder request, String body) throws Exception {
        request.header("Authorization", "Bearer " + token);
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(body);
        }
        return mvc.perform(request);
    }

    private JsonNode read(ResultActions result) throws Exception {
        return json.readTree(result.andReturn().getResponse().getContentAsString());
    }

    private String login(String email) throws Exception {
        String body = json.writeValueAsString(Map.of("email", email, "password", "Demo2026!"));
        var result = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andReturn();
        return json.readTree(result.getResponse().getContentAsString()).get("token").asText();
    }
}
