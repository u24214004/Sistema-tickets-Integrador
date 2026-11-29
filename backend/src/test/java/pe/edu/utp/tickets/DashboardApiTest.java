package pe.edu.utp.tickets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class DashboardApiTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper json;

    @Test
    void anonymousCannotReadDashboard() throws Exception {
        mvc.perform(get("/api/dashboard")).andExpect(status().isUnauthorized());
    }

    @Test
    void clientDashboardOnlyCountsOwnCompanyAndHidesInternalSections() throws Exception {
        String client = login("cliente@demo.local");
        createTicket(client, "Panel cliente");

        JsonNode dashboard = dashboard(client);
        JsonNode summary = read(get("/api/tickets/summary"), client);

        assertThat(dashboard.get("total").asLong()).isEqualTo(summary.get("total").asLong());
        assertThat(sum(dashboard.get("byStatus"))).isEqualTo(dashboard.get("total").asLong());
        assertThat(sum(dashboard.get("bySeverity"))).isEqualTo(dashboard.get("total").asLong());
        assertThat(dashboard.get("workload")).isEmpty();
        assertThat(dashboard.get("openByCompany")).isEmpty();
        assertThat(dashboard.get("assignedToMe").isNull()).isTrue();
        for (JsonNode activity : dashboard.get("recentActivity")) {
            long ticketId = activity.get("ticketId").asLong();
            // Every ticket in the activity feed must be visible to this client.
            mvc.perform(get("/api/tickets/" + ticketId).header("Authorization", "Bearer " + client))
                    .andExpect(status().isOk());
        }
    }

    @Test
    void internalDashboardSeesAllCompaniesWorkloadAndTodayTrend() throws Exception {
        String team = login("equipo@demo.local");
        createTicket(login("otrocliente@demo.local"), "Panel interno");

        JsonNode dashboard = dashboard(team);
        JsonNode summary = read(get("/api/tickets/summary"), team);

        assertThat(dashboard.get("total").asLong()).isEqualTo(summary.get("total").asLong());
        assertThat(dashboard.get("createdPerDay")).hasSize(14);
        JsonNode today = dashboard.get("createdPerDay").get(13);
        assertThat(today.get("count").asLong()).isPositive();
        assertThat(dashboard.get("openByCompany").findValuesAsText("name"))
                .contains("Andina Industrial S.A.C.", "Comercial del Pacífico S.A.C.");
        assertThat(dashboard.get("workload").findValuesAsText("name")).contains("Lucía Ramos");
        assertThat(dashboard.get("recentActivity").size()).isBetween(1, 8);
        assertThat(dashboard.get("recentActivity").get(0).get("ticketCode").asText()).startsWith("TC-");
    }

    @Test
    void resolvingTicketFeedsAverageResolutionTime() throws Exception {
        String team = login("equipo@demo.local");
        long ticketId = createTicket(login("cliente@demo.local"), "Panel resolución");

        mvc.perform(put("/api/tickets/" + ticketId)
                        .header("Authorization", "Bearer " + team)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Panel resolución\",\"description\":\"Detalle\","
                                + "\"severity\":\"MEDIA\",\"status\":\"RESUELTO\",\"companyId\":1}"))
                .andExpect(status().isOk());

        JsonNode dashboard = dashboard(team);
        assertThat(dashboard.get("resolvedMeasured").asLong()).isPositive();
        assertThat(dashboard.get("averageResolutionHours").asDouble()).isGreaterThanOrEqualTo(0.0);
    }

    private JsonNode dashboard(String token) throws Exception {
        return read(get("/api/dashboard"), token);
    }

    private JsonNode read(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder request,
                          String token) throws Exception {
        var result = mvc.perform(request.header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn();
        return json.readTree(result.getResponse().getContentAsString());
    }

    private static long sum(JsonNode counts) {
        long total = 0;
        for (JsonNode c : counts) {
            total += c.get("count").asLong();
        }
        return total;
    }

    private long createTicket(String token, String title) throws Exception {
        var result = mvc.perform(post("/api/tickets")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"" + title + "\",\"description\":\"Detalle\",\"severity\":\"MEDIA\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        return json.readTree(result.getResponse().getContentAsString()).get("id").asLong();
    }

    private String login(String email) throws Exception {
        String body = json.writeValueAsString(Map.of("email", email, "password", "Demo2026!"));
        var result = mvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andReturn();
        return json.readTree(result.getResponse().getContentAsString()).get("token").asText();
    }
}
