package pe.edu.utp.tickets;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * Uses a low limit and its own context so the blocked accounts never affect other API tests.
 * Each test uses a different client address so the per-address counter stays independent.
 */
@SpringBootTest(properties = {
        "app.login.max-failures-per-account=3",
        "app.login.max-failures-per-address=6"
})
@AutoConfigureMockMvc
@ActiveProfiles("test")
class LoginProtectionApiTest {

    private static final String PASSWORD = "Demo2026!";

    @Autowired
    private MockMvc mvc;

    private ResultActions login(String email, String password, String address) throws Exception {
        return mvc.perform(post("/api/auth/login")
                .with(request -> {
                    request.setRemoteAddr(address);
                    return request;
                })
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}"));
    }

    @Test
    void accountIsBlockedAfterLimitEvenWithCorrectPassword() throws Exception {
        // Given
        for (int i = 0; i < 3; i++) {
            login("otrocliente@demo.local", "incorrecta", "10.0.0.1").andExpect(status().isUnauthorized());
        }

        // When / Then
        login("otrocliente@demo.local", PASSWORD, "10.0.0.1")
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string("Retry-After", "900"))
                .andExpect(jsonPath("$.message")
                        .value("Demasiados intentos fallidos. Intenta nuevamente en 15 minutos."))
                .andExpect(jsonPath("$.token").doesNotExist());
    }

    @Test
    void blockedAccountDoesNotAffectOtherAccounts() throws Exception {
        // Given
        for (int i = 0; i < 3; i++) {
            login("bloqueado@demo.local", "incorrecta", "10.0.0.2").andExpect(status().isUnauthorized());
        }

        // When / Then
        login("cliente@demo.local", PASSWORD, "10.0.0.2")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").isNotEmpty());
    }

    @Test
    void successfulLoginResetsAccountFailures() throws Exception {
        // Given
        login("equipo@demo.local", "incorrecta", "10.0.0.3").andExpect(status().isUnauthorized());
        login("equipo@demo.local", "incorrecta", "10.0.0.3").andExpect(status().isUnauthorized());
        login("equipo@demo.local", PASSWORD, "10.0.0.3").andExpect(status().isOk());

        // When
        login("equipo@demo.local", "incorrecta", "10.0.0.3").andExpect(status().isUnauthorized());
        login("equipo@demo.local", "incorrecta", "10.0.0.3").andExpect(status().isUnauthorized());

        // Then
        login("equipo@demo.local", PASSWORD, "10.0.0.3").andExpect(status().isOk());
    }

    @Test
    void unknownAccountIsThrottledLikeAnExistingOne() throws Exception {
        // Given
        for (int i = 0; i < 3; i++) {
            login("nadie@demo.local", "incorrecta", "10.0.0.4")
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.message").value("Credenciales incorrectas"));
        }

        // When / Then
        login("nadie@demo.local", "incorrecta", "10.0.0.4").andExpect(status().isTooManyRequests());
    }

    @Test
    void addressIsBlockedWhenSprayingManyAccounts() throws Exception {
        // Given
        for (int i = 0; i < 6; i++) {
            login("spray" + i + "@demo.local", "incorrecta", "10.0.0.5").andExpect(status().isUnauthorized());
        }

        // When / Then
        login("cliente@demo.local", PASSWORD, "10.0.0.5").andExpect(status().isTooManyRequests());
        login("cliente@demo.local", PASSWORD, "10.0.0.6").andExpect(status().isOk());
    }
}
