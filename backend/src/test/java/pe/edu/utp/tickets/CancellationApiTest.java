package pe.edu.utp.tickets;

import java.time.LocalDate;
import java.time.ZoneId;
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

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class CancellationApiTest {

    private static final String REOPEN = "{\"title\":\"Cancelación\",\"description\":\"Detalle\","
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
                "{\"title\":\"Cancelación\",\"description\":\"Detalle\",\"severity\":\"MEDIA\"}")
                .andExpect(status().isCreated())).get("id").asLong();
    }

    @Test
    void teamCancelsTicketAndRecordsWhoAndWhen() throws Exception {
        send(team, post("/api/tickets/" + ticketId + "/cancel"), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELADO"))
                .andExpect(jsonPath("$.cancelledByName").value("Equipo TechConsulting"))
                .andExpect(jsonPath("$.cancelledAt").isNotEmpty());

        JsonNode history = read(send(client, get("/api/tickets/" + ticketId + "/events"), null));
        JsonNode last = history.get(history.size() - 1);
        assertThat(last.get("action").asText()).isEqualTo("CAMBIO_ESTADO");
        assertThat(last.get("detail").asText()).isEqualTo("ABIERTO -> CANCELADO");
        assertThat(last.get("actorName").asText()).isEqualTo("Equipo TechConsulting");
    }

    @Test
    void cancellingKeepsTicketCommentsHoursAndHistory() throws Exception {
        send(client, post("/api/tickets/" + ticketId + "/comments"), "{\"body\":\"Ya no es necesario\"}")
                .andExpect(status().isCreated());
        var entry = Map.of("workDate", LocalDate.now(ZoneId.of("America/Lima")).toString(), "minutes", 15,
                "description", "Revisión inicial", "billable", true);
        send(team, post("/api/tickets/" + ticketId + "/time-entries"), json.writeValueAsString(entry))
                .andExpect(status().isCreated());
        int eventsBefore = read(send(team, get("/api/tickets/" + ticketId + "/events"), null)).size();

        send(team, post("/api/tickets/" + ticketId + "/cancel"), null).andExpect(status().isOk());

        send(client, get("/api/tickets/" + ticketId), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELADO"))
                .andExpect(jsonPath("$.loggedMinutes").value(15));
        send(client, get("/api/tickets/" + ticketId + "/comments"), null)
                .andExpect(jsonPath("$[0].body").value("Ya no es necesario"));
        JsonNode hours = read(send(team, get("/api/tickets/" + ticketId + "/time-entries"), null));
        assertThat(hours.get("totalMinutes").asInt()).isEqualTo(15);
        assertThat(read(send(team, get("/api/tickets/" + ticketId + "/events"), null)).size())
                .isEqualTo(eventsBefore + 1);
    }

    @Test
    void apiRejectsReopeningOrChangingCancelledTicket() throws Exception {
        send(team, post("/api/tickets/" + ticketId + "/cancel"), null).andExpect(status().isOk());

        for (String target : new String[] {"ABIERTO", "EN_PROCESO", "EN_ESPERA", "RESUELTO", "CANCELADO"}) {
            send(team, put("/api/tickets/" + ticketId), REOPEN.formatted(target))
                    .andExpect(status().isConflict());
        }
        send(team, post("/api/tickets/" + ticketId + "/cancel"), null)
                .andExpect(status().isConflict());
        send(team, put("/api/tickets/" + ticketId + "/assignee"), "{\"assigneeId\":null}")
                .andExpect(status().isConflict());

        send(team, get("/api/tickets/" + ticketId), null)
                .andExpect(jsonPath("$.status").value("CANCELADO"))
                .andExpect(jsonPath("$.cancelledByName").value("Equipo TechConsulting"));
    }

    @Test
    void onlyTheCancelActionCanCancel() throws Exception {
        send(client, post("/api/tickets/" + ticketId + "/cancel"), null)
                .andExpect(status().isForbidden());
        send(team, put("/api/tickets/" + ticketId), REOPEN.formatted("CANCELADO"))
                .andExpect(status().isBadRequest());

        send(team, get("/api/tickets/" + ticketId), null)
                .andExpect(jsonPath("$.status").value("ABIERTO"))
                .andExpect(jsonPath("$.cancelledByName").doesNotExist());
    }

    @Test
    void cancelledTicketIsNotCountedAsResolvedNorActive() throws Exception {
        JsonNode summaryBefore = read(send(team, get("/api/tickets/summary"), null));
        JsonNode before = read(send(team, get("/api/dashboard"), null));

        send(team, post("/api/tickets/" + ticketId + "/cancel"), null).andExpect(status().isOk());

        JsonNode summaryAfter = read(send(team, get("/api/tickets/summary"), null));
        JsonNode after = read(send(team, get("/api/dashboard"), null));
        assertThat(summaryAfter.get("resolved").asLong()).isEqualTo(summaryBefore.get("resolved").asLong());
        assertThat(count(after.get("byStatus"), "RESUELTO")).isEqualTo(count(before.get("byStatus"), "RESUELTO"));
        assertThat(count(after.get("byStatus"), "CANCELADO")).isEqualTo(count(before.get("byStatus"), "CANCELADO") + 1);
        assertThat(after.get("resolvedMeasured").asLong()).isEqualTo(before.get("resolvedMeasured").asLong());
        assertThat(after.get("unassignedOpen").asLong()).isEqualTo(before.get("unassignedOpen").asLong() - 1);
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
