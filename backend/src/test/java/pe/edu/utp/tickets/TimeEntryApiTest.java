package pe.edu.utp.tickets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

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

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class TimeEntryApiTest {

    private static final AtomicLong SEQ = new AtomicLong(System.nanoTime() % 1_000_000L);
    private static final LocalDate TODAY = LocalDate.now(ZoneId.of("America/Lima"));

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper json;

    private String team;
    private String client;
    private String consultant;
    private long consultantId;
    private long ticketId;

    /** A fresh consultant and ticket per test, so daily totals never mix between tests. */
    @BeforeEach
    void setUp() throws Exception {
        team = token("equipo@demo.local");
        client = token("cliente@demo.local");
        String email = "horas" + SEQ.incrementAndGet() + "@techconsulting.pe";
        var body = Map.of("name", "Consultor " + SEQ.get(), "email", email, "role", "INTERNO",
                "password", "Horas2026");
        consultantId = idOf(send(team, post("/api/users"), json.writeValueAsString(body)).andExpect(status().isCreated()));
        consultant = token(email, "Horas2026");
        ticketId = idOf(send(client, post("/api/tickets"),
                "{\"title\":\"Horas\",\"description\":\"Detalle\",\"severity\":\"MEDIA\"}"));
    }

    @Test
    void consultantLogsHoursAndClientSeesThemReadOnly() throws Exception {
        send(consultant, post("/api/tickets/" + ticketId + "/time-entries"), entry(TODAY, 90, "Análisis", true))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.minutes").value(90))
                .andExpect(jsonPath("$.editable").value(true));
        send(consultant, post("/api/tickets/" + ticketId + "/time-entries"), entry(TODAY, 30, "Coordinación", false))
                .andExpect(status().isCreated());

        JsonNode forClient = read(client, get("/api/tickets/" + ticketId + "/time-entries"));
        assertThat(forClient.get("totalMinutes").asLong()).isEqualTo(120);
        assertThat(forClient.get("billableMinutes").asLong()).isEqualTo(90);
        assertThat(forClient.get("entries").findValuesAsText("editable")).containsOnly("false");

        JsonNode ticket = read(client, get("/api/tickets/" + ticketId));
        assertThat(ticket.get("loggedMinutes").asInt()).isEqualTo(120);

        JsonNode history = read(client, get("/api/tickets/" + ticketId + "/events"));
        assertThat(history.findValuesAsText("action")).contains("HORAS_REGISTRADAS");
        assertThat(history.findValuesAsText("detail")).contains("1.5 h", "0.5 h");
    }

    @Test
    void clientCannotLogHoursAndOtherCompanyCannotReadThem() throws Exception {
        send(client, post("/api/tickets/" + ticketId + "/time-entries"), entry(TODAY, 60, "x", true))
                .andExpect(status().isForbidden());
        send(token("otrocliente@demo.local"), get("/api/tickets/" + ticketId + "/time-entries"), null)
                .andExpect(status().isNotFound());
    }

    @Test
    void entriesFollowQuarterHoursDatesAndTheDailyLimit() throws Exception {
        String path = "/api/tickets/" + ticketId + "/time-entries";
        send(consultant, post(path), entry(TODAY, 20, "x", true))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Registra las horas en tramos de 15 minutos"));
        send(consultant, post(path), entry(TODAY.plusDays(1), 60, "x", true))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("No se pueden registrar horas en fechas futuras"));
        send(consultant, post(path), entry(TODAY.withDayOfMonth(1).minusDays(1), 60, "x", true))
                .andExpect(status().isConflict());
        send(consultant, post(path), entry(TODAY, 600, "Jornada larga", true)).andExpect(status().isCreated());
        send(consultant, post(path), entry(TODAY, 180, "Excede", true))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.endsWith("el máximo diario es 12 h")));
        send(consultant, post(path), entry(TODAY, 120, "Completa 12 h", true)).andExpect(status().isCreated());
    }

    @Test
    void onlyTheAuthorEditsOrDeletesAndTheHistoryKeepsTrack() throws Exception {
        long id = idOf(send(consultant, post("/api/tickets/" + ticketId + "/time-entries"),
                entry(TODAY, 60, "Primera versión", true)).andExpect(status().isCreated()));

        send(team, put("/api/time-entries/" + id), entry(TODAY, 45, "Otro", true))
                .andExpect(status().isForbidden());
        send(consultant, put("/api/time-entries/" + id), entry(TODAY, 45, "Corregido", false))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.minutes").value(45))
                .andExpect(jsonPath("$.billable").value(false));
        send(consultant, delete("/api/time-entries/" + id), null).andExpect(status().isNoContent());

        JsonNode hours = read(consultant, get("/api/tickets/" + ticketId + "/time-entries"));
        assertThat(hours.get("entries")).isEmpty();
        JsonNode history = read(team, get("/api/tickets/" + ticketId + "/events"));
        assertThat(history.findValuesAsText("action"))
                .contains("HORAS_REGISTRADAS", "HORAS_CORREGIDAS", "HORAS_ELIMINADAS");
    }

    @Test
    void teamCanLogForAnotherConsultantAndTheyFindItInTheirWeek() throws Exception {
        var body = new LinkedHashMap<String, Object>();
        body.put("workDate", TODAY.toString());
        body.put("minutes", 75);
        body.put("description", "Visita en sitio");
        body.put("billable", true);
        body.put("consultantId", consultantId);
        send(team, post("/api/tickets/" + ticketId + "/time-entries"), json.writeValueAsString(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.consultantId").value(consultantId));

        JsonNode week = read(consultant, get("/api/time-entries/mine?from=" + TODAY.minusDays(6) + "&to=" + TODAY));
        assertThat(week.findValuesAsText("description")).contains("Visita en sitio");
        assertThat(week.get(0).get("ticketCode").asText()).startsWith("TC-");

        // Logged by someone else in the consultant's name: it says who did the work.
        JsonNode history = read(team, get("/api/tickets/" + ticketId + "/events"));
        assertThat(history.findValuesAsText("detail")).anyMatch(d -> d.startsWith("1.25 h · Consultor"));

        send(client, get("/api/time-entries/mine?from=" + TODAY + "&to=" + TODAY), null)
                .andExpect(status().isForbidden());
    }

    @Test
    void dashboardShowsHoursOfTheMonth() throws Exception {
        long before = read(client, get("/api/dashboard")).get("minutesThisMonth").asLong();
        send(consultant, post("/api/tickets/" + ticketId + "/time-entries"), entry(TODAY, 60, "Panel", true))
                .andExpect(status().isCreated());
        assertThat(read(client, get("/api/dashboard")).get("minutesThisMonth").asLong()).isEqualTo(before + 60);
    }

    private String entry(LocalDate day, int minutes, String description, boolean billable) throws Exception {
        return json.writeValueAsString(Map.of("workDate", day.toString(), "minutes", minutes,
                "description", description, "billable", billable));
    }

    private ResultActions send(String token, MockHttpServletRequestBuilder request, String body) throws Exception {
        request.header("Authorization", "Bearer " + token);
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(body);
        }
        return mvc.perform(request);
    }

    private JsonNode read(String token, MockHttpServletRequestBuilder request) throws Exception {
        return json.readTree(send(token, request, null).andExpect(status().isOk()).andReturn()
                .getResponse().getContentAsString());
    }

    private long idOf(ResultActions result) throws Exception {
        return json.readTree(result.andReturn().getResponse().getContentAsString()).get("id").asLong();
    }

    private String token(String email) throws Exception {
        return token(email, "Demo2026!");
    }

    private String token(String email, String password) throws Exception {
        var response = mvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("email", email, "password", password))))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse();
        return json.readTree(response.getContentAsString()).get("token").asText();
    }
}
