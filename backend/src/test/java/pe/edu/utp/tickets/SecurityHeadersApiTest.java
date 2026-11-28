package pe.edu.utp.tickets;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

// The origin is pinned so the test never depends on a developer's local .env file.
@SpringBootTest(properties = "app.cors-origin=http://localhost:5173")
@AutoConfigureMockMvc
@ActiveProfiles("test")
class SecurityHeadersApiTest {

    @Autowired
    private MockMvc mvc;

    private static void expectHardenedHeaders(ResultActions result) throws Exception {
        result.andExpect(header().string("Content-Security-Policy",
                        "default-src 'self'; object-src 'none'; base-uri 'self'; form-action 'self'; frame-ancestors 'none'"))
                .andExpect(header().string("X-Frame-Options", "DENY"))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string("Referrer-Policy", "no-referrer"))
                .andExpect(header().string("Permissions-Policy", "camera=(), microphone=(), geolocation=(), payment=()"))
                .andExpect(header().string("Cache-Control", "no-cache, no-store, max-age=0, must-revalidate"));
    }

    @Test
    void publicEndpointSendsSecurityHeaders() throws Exception {
        // When
        var result = mvc.perform(get("/api/health")).andExpect(status().isOk());

        // Then
        expectHardenedHeaders(result);
        result.andExpect(header().doesNotExist("Strict-Transport-Security"));
    }

    @Test
    void unauthorizedResponseAlsoSendsSecurityHeaders() throws Exception {
        // When
        var result = mvc.perform(get("/api/tickets")).andExpect(status().isUnauthorized());

        // Then
        expectHardenedHeaders(result);
    }

    @Test
    void httpsResponseAddsStrictTransportSecurity() throws Exception {
        // When / Then
        mvc.perform(get("/api/health").secure(true))
                .andExpect(header().string("Strict-Transport-Security", "max-age=31536000 ; includeSubDomains"));
    }

    @Test
    void corsPreflightRejectsUnknownOrigin() throws Exception {
        // When / Then
        mvc.perform(options("/api/tickets")
                        .header("Origin", "https://evil.example")
                        .header("Access-Control-Request-Method", "GET"))
                .andExpect(status().isForbidden())
                .andExpect(header().doesNotExist("Access-Control-Allow-Origin"));
    }

    @Test
    void corsPreflightAllowsConfiguredFrontendOrigin() throws Exception {
        // When / Then
        mvc.perform(options("/api/tickets")
                        .header("Origin", "http://localhost:5173")
                        .header("Access-Control-Request-Method", "GET"))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:5173"));
    }
}
