package pe.edu.utp.tickets;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.forwardedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Checks the single-JAR deployment contract from the S30 workshop: a public health check,
 * no other actuator endpoint exposed, and the bundled frontend served without login.
 * src/test/resources/static stands in for the frontend that Build-Release.ps1 copies.
 */
// Metrics password pinned empty so the test never depends on a local .env file.
@SpringBootTest(properties = "app.metrics.password=")
@AutoConfigureMockMvc
@ActiveProfiles("test")
class DeploymentApiTest {

    @Autowired
    private MockMvc mvc;

    @Test
    void actuatorHealthIsPublicAndHidesDetails() throws Exception {
        // When / Then
        mvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.components").doesNotExist())
                .andExpect(jsonPath("$.details").doesNotExist());
    }

    @Test
    void otherActuatorEndpointsAreNotExposedEvenToInternalUsers() throws Exception {
        // Given
        var internal = jwt().authorities(new SimpleGrantedAuthority("ROLE_INTERNO"));

        // When / Then
        for (String endpoint : new String[] {"/actuator/env", "/actuator/beans", "/actuator/configprops"}) {
            mvc.perform(get(endpoint).with(internal)).andExpect(status().isNotFound());
        }
    }

    @Test
    void metricsStayClosedWhenNoMetricsPasswordIsConfigured() throws Exception {
        // When / Then
        mvc.perform(get("/actuator/prometheus")).andExpect(status().isForbidden());
        mvc.perform(get("/actuator/prometheus").with(httpBasic("prometheus", "")))
                .andExpect(status().isForbidden());
        mvc.perform(get("/actuator/info")).andExpect(status().isForbidden());
    }

    @Test
    void actuatorEndpointsRequireLoginForAnonymousCallers() throws Exception {
        // When / Then
        mvc.perform(get("/actuator/env")).andExpect(status().isUnauthorized());
    }

    @Test
    void rootServesBundledFrontendWithoutLogin() throws Exception {
        // When / Then
        mvc.perform(get("/"))
                .andExpect(status().isOk())
                .andExpect(forwardedUrl("index.html"))
                .andExpect(header().exists("Content-Security-Policy"));
        mvc.perform(get("/index.html"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("<div id=\"root\"></div>")));
    }

    @Test
    void frontendAssetsAreServedWithoutLogin() throws Exception {
        // When / Then
        mvc.perform(get("/assets/app.js"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("bundled")));
    }

    @Test
    void apiStillRequiresLoginWhenFrontendIsPublic() throws Exception {
        // When / Then
        mvc.perform(get("/api/tickets")).andExpect(status().isUnauthorized());
        mvc.perform(get("/otra-ruta")).andExpect(status().isUnauthorized());
    }
}
