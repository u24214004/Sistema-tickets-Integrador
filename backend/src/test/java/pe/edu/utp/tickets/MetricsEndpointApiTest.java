package pe.edu.utp.tickets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.micrometer.core.instrument.MeterRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.actuate.observability.AutoConfigureObservability;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Monitoring contract from the S31 workshop: Prometheus can scrape with its own
 * credentials, nobody else can, and the metrics the dashboard and alerts use exist.
 */
@SpringBootTest(properties = "app.metrics.password=test-only-metrics-password")
// Spring Boot disables metrics exporters in tests unless this is present.
@AutoConfigureObservability
@AutoConfigureMockMvc
@ActiveProfiles("test")
class MetricsEndpointApiTest {

    private static final String PASSWORD = "test-only-metrics-password";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private MeterRegistry registry;

    @Test
    void prometheusEndpointRequiresMetricsCredentials() throws Exception {
        // When / Then
        mvc.perform(get("/actuator/prometheus")).andExpect(status().isUnauthorized());
        mvc.perform(get("/actuator/prometheus").with(httpBasic("prometheus", "incorrecta")))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void internalUserIsForbiddenFromMetrics() throws Exception {
        // When / Then: being an authenticated application user is not enough without the METRICS role
        mvc.perform(get("/actuator/prometheus").with(jwt().authorities(new SimpleGrantedAuthority("ROLE_INTERNO"))))
                .andExpect(status().isForbidden());
    }

    @Test
    void prometheusScrapeExposesGoldenSignalMetrics() throws Exception {
        // Given: one API request so the HTTP timer has data
        mvc.perform(get("/api/health")).andExpect(status().isOk());

        // When / Then
        mvc.perform(get("/actuator/prometheus").with(httpBasic("prometheus", PASSWORD)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("http_server_requests_seconds_bucket{")))
                .andExpect(content().string(containsString("application=\"techconsulting-tickets\"")))
                .andExpect(content().string(containsString("jvm_memory_used_bytes{")))
                .andExpect(content().string(containsString("process_cpu_usage")))
                .andExpect(content().string(containsString("hikaricp_connections_pending")));
    }

    @Test
    void failedLoginIsCountedAndExported() throws Exception {
        // Given
        double before = loginCount("failure");

        // When
        mvc.perform(post("/api/auth/login")
                        .with(request -> {
                            request.setRemoteAddr("10.9.9.9");
                            return request;
                        })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"metricas@demo.local\",\"password\":\"incorrecta\"}"))
                .andExpect(status().isUnauthorized());

        // Then
        assertThat(loginCount("failure")).isEqualTo(before + 1);
        mvc.perform(get("/actuator/prometheus").with(httpBasic("prometheus", PASSWORD)))
                .andExpect(content().string(containsString(
                        "tickets_login_attempts_total{application=\"techconsulting-tickets\",outcome=\"failure\"}")));
    }

    @Test
    void infoShowsBuildVersionToMetricsUser() throws Exception {
        // When / Then
        mvc.perform(get("/actuator/info")).andExpect(status().isUnauthorized());
        mvc.perform(get("/actuator/info").with(httpBasic("prometheus", PASSWORD)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.java.version").exists());
    }

    @Test
    void healthStaysPublic() throws Exception {
        // When / Then
        mvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
    }

    private double loginCount(String outcome) {
        return registry.get("tickets.login.attempts").tag("outcome", outcome).counter().count();
    }
}
