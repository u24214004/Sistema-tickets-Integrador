package pe.edu.utp.tickets.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import jakarta.mail.Message;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.util.ReflectionTestUtils;
import pe.edu.utp.tickets.auth.AppUser;
import pe.edu.utp.tickets.auth.Role;
import pe.edu.utp.tickets.company.Company;
import pe.edu.utp.tickets.ticket.Severity;
import pe.edu.utp.tickets.ticket.Ticket;

@ExtendWith(MockitoExtension.class)
class NotificationSenderTest {

    @Mock
    private NotificationRepository notifications;

    @Mock
    private ObjectProvider<JavaMailSender> provider;

    @Mock
    private JavaMailSender mailSender;

    private final SimpleMeterRegistry metrics = new SimpleMeterRegistry();
    private Notification notification;

    @BeforeEach
    void setUp() {
        var company = new Company("20100000000", "Acme SAC");
        var client = new AppUser("Valeria", "valeria@example.com", "hash", Role.CLIENTE, company);
        ReflectionTestUtils.setField(client, "id", 10L);
        var ticket = new Ticket(company, client, "VPN caída", "Sin acceso", Severity.ALTA);
        ReflectionTestUtils.setField(ticket, "id", 7L);
        notification = new Notification(ticket, client, "CREATED", "[TC] Recibimos tu solicitud",
                "<p>Hola</p>", NotificationStatus.PENDIENTE);
        when(notifications.findById(1L)).thenReturn(Optional.of(notification));
    }

    @Test
    void successfulDeliveryIsMarkedAsSentAndCounted() throws Exception {
        when(provider.getIfAvailable()).thenReturn(mailSender);
        when(mailSender.createMimeMessage()).thenReturn(new MimeMessage((Session) null));

        sender("").deliver(1L);

        var message = ArgumentCaptor.forClass(MimeMessage.class);
        verify(mailSender).send(message.capture());
        assertThat(message.getValue().getRecipients(Message.RecipientType.TO)[0].toString())
                .isEqualTo("valeria@example.com");
        assertThat(message.getValue().getSubject()).isEqualTo("[TC] Recibimos tu solicitud");
        assertThat(notification.getStatus()).isEqualTo(NotificationStatus.ENVIADO);
        assertThat(notification.getSentAt()).isNotNull();
        assertThat(metrics.counter("tickets.notifications", "status", "enviado").count()).isEqualTo(1);
    }

    @Test
    void smtpFailureIsRecordedForRetry() {
        when(provider.getIfAvailable()).thenReturn(mailSender);
        when(mailSender.createMimeMessage()).thenReturn(new MimeMessage((Session) null));
        doThrow(new MailSendException("Connection refused")).when(mailSender).send(any(MimeMessage.class));

        sender("").deliver(1L);

        assertThat(notification.getStatus()).isEqualTo(NotificationStatus.FALLIDO);
        assertThat(notification.getAttempts()).isEqualTo(1);
        assertThat(notification.getLastError()).contains("Connection refused");
        assertThat(metrics.counter("tickets.notifications", "status", "fallido").count()).isEqualTo(1);
    }

    @Test
    void redirectSendsToDemoInboxAndKeepsRealRecipientInSubject() throws Exception {
        when(provider.getIfAvailable()).thenReturn(mailSender);
        when(mailSender.createMimeMessage()).thenReturn(new MimeMessage((Session) null));

        sender("demo@example.com").deliver(1L);

        var message = ArgumentCaptor.forClass(MimeMessage.class);
        verify(mailSender).send(message.capture());
        assertThat(message.getValue().getRecipients(Message.RecipientType.TO)[0].toString())
                .isEqualTo("demo@example.com");
        assertThat(message.getValue().getSubject()).endsWith("(para valeria@example.com)");
    }

    @Test
    void missingSmtpConfigurationFailsWithoutThrowing() {
        when(provider.getIfAvailable()).thenReturn(null);

        sender("").deliver(1L);

        assertThat(notification.getStatus()).isEqualTo(NotificationStatus.FALLIDO);
        assertThat(notification.getLastError()).contains("spring.mail.host");
    }

    @Test
    void alreadySentNotificationIsNotSentTwice() {
        notification.markSent();

        sender("").deliver(1L);

        verify(provider, never()).getIfAvailable();
    }

    private NotificationSender sender(String redirectTo) {
        var settings = new MailSettings(true, "soporte@example.com", redirectTo, "http://localhost:5173", 3);
        return new NotificationSender(notifications, provider, settings, metrics);
    }
}
