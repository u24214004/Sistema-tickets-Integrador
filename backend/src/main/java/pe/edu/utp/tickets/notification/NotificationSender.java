package pe.edu.utp.tickets.notification;

import java.util.EnumMap;
import java.util.Map;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.mail.MessagingException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mail.MailException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Sends one stored notification through SMTP and records the outcome. */
@Service
public class NotificationSender {

    private static final Logger log = LoggerFactory.getLogger(NotificationSender.class);

    private final NotificationRepository notifications;
    private final ObjectProvider<JavaMailSender> mailSender;
    private final MailSettings settings;
    private final Map<NotificationStatus, Counter> outcomes = new EnumMap<>(NotificationStatus.class);

    public NotificationSender(
            NotificationRepository notifications,
            ObjectProvider<JavaMailSender> mailSender,
            MailSettings settings,
            MeterRegistry metrics
    ) {
        this.notifications = notifications;
        this.mailSender = mailSender;
        this.settings = settings;
        for (var status : new NotificationStatus[] {NotificationStatus.ENVIADO, NotificationStatus.FALLIDO}) {
            outcomes.put(status, Counter.builder("tickets.notifications")
                    .description("Correos de notificación por resultado")
                    .tag("status", status.name().toLowerCase())
                    .register(metrics));
        }
    }

    @Transactional
    public void deliver(long id) {
        Notification notification = notifications.findById(id).orElse(null);
        if (notification == null
                || notification.getStatus() == NotificationStatus.ENVIADO
                || notification.getStatus() == NotificationStatus.OMITIDO) {
            return;
        }

        JavaMailSender sender = mailSender.getIfAvailable();
        if (sender == null) {
            notification.markFailed("No hay un servidor SMTP configurado (spring.mail.host)");
            outcomes.get(NotificationStatus.FALLIDO).increment();
            log.warn("Correo id={} no enviado: falta configurar spring.mail.host", id);
            return;
        }

        try {
            var message = sender.createMimeMessage();
            var helper = new MimeMessageHelper(message, "UTF-8");
            helper.setFrom(settings.from());
            if (settings.redirects()) {
                helper.setTo(settings.redirectTo());
                helper.setSubject(notification.getSubject() + " (para " + notification.getRecipientEmail() + ")");
            } else {
                helper.setTo(notification.getRecipientEmail());
                helper.setSubject(notification.getSubject());
            }
            helper.setText(notification.getBody(), true);
            sender.send(message);

            notification.markSent();
            outcomes.get(NotificationStatus.ENVIADO).increment();
            log.info("Correo enviado id={} ticket_id={} destinatario_id={} tipo={}",
                    id, notification.getTicket() == null ? null : notification.getTicket().getId(),
                    notification.getRecipient().getId(), notification.getKind());
        } catch (MailException | MessagingException e) {
            notification.markFailed(e.getMessage());
            outcomes.get(NotificationStatus.FALLIDO).increment();
            log.warn("Correo id={} falló (intento {} de {}): {}",
                    id, notification.getAttempts(), settings.maxAttempts(), e.getMessage());
        }
    }
}
