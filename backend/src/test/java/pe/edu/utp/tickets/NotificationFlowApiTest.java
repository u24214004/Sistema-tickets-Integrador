package pe.edu.utp.tickets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import pe.edu.utp.tickets.notification.Notification;
import pe.edu.utp.tickets.notification.NotificationRepository;
import pe.edu.utp.tickets.notification.NotificationStatus;

/** Full path: API change → commit → async listener → template → SMTP (mocked) → stored outcome. */
@SpringBootTest(properties = "app.mail.enabled=true")
@AutoConfigureMockMvc
@ActiveProfiles("test")
class NotificationFlowApiTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper json;

    @Autowired
    private NotificationRepository notifications;

    @MockitoBean
    private JavaMailSender mailSender;

    @BeforeEach
    void stubMimeMessages() {
        when(mailSender.createMimeMessage()).thenAnswer(call -> new MimeMessage((Session) null));
    }

    @Test
    void creatingTicketSendsRenderedEmailsAfterCommit() throws Exception {
        var result = mvc.perform(post("/api/tickets")
                        .header("Authorization", "Bearer " + login("cliente@demo.local"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Correo <prueba>\",\"description\":\"Detalle\",\"severity\":\"ALTA\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        long ticketId = json.readTree(result.getResponse().getContentAsString()).get("id").asLong();

        verify(mailSender, timeout(5000).atLeastOnce()).send(any(MimeMessage.class));
        List<Notification> sent = awaitSent(ticketId, 3);

        // Requester confirmation + both internal demo users.
        assertThat(sent).extracting(Notification::getRecipientEmail)
                .containsExactlyInAnyOrder("cliente@demo.local", "equipo@demo.local", "consultor@demo.local");
        assertThat(sent).allSatisfy(n -> {
            assertThat(n.getStatus()).isEqualTo(NotificationStatus.ENVIADO);
            assertThat(n.getBody()).contains("TC-").contains("Andina Industrial");
            // Thymeleaf escapes user text, so a ticket title cannot inject HTML into the e-mail.
            assertThat(n.getBody()).contains("Correo &lt;prueba&gt;").doesNotContain("Correo <prueba>");
        });
    }

    private List<Notification> awaitSent(long ticketId, int expected) throws InterruptedException {
        Instant deadline = Instant.now().plus(Duration.ofSeconds(5));
        List<Notification> found = List.of();
        while (Instant.now().isBefore(deadline)) {
            found = notifications.findByTicketIdOrderByIdAsc(ticketId);
            if (found.size() >= expected
                    && found.stream().allMatch(n -> n.getStatus() == NotificationStatus.ENVIADO)) {
                return found;
            }
            Thread.sleep(100);
        }
        return found;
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
