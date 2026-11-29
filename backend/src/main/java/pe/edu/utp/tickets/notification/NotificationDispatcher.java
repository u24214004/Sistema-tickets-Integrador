package pe.edu.utp.tickets.notification;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Connects ticket activity with e-mail delivery. Runs after the ticket change commits and on
 * a separate thread, so the user never waits for the mail server and a mail failure never
 * undoes the ticket change.
 */
@Component
public class NotificationDispatcher {

    private static final Logger log = LoggerFactory.getLogger(NotificationDispatcher.class);

    private final NotificationPlanner planner;
    private final NotificationSender sender;
    private final NotificationRepository notifications;
    private final MailSettings settings;

    public NotificationDispatcher(
            NotificationPlanner planner,
            NotificationSender sender,
            NotificationRepository notifications,
            MailSettings settings
    ) {
        this.planner = planner;
        this.sender = sender;
        this.notifications = notifications;
        this.settings = settings;
    }

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onActivity(TicketActivity activity) {
        try {
            planner.prepare(activity).forEach(sender::deliver);
        } catch (RuntimeException e) {
            log.error("No se pudieron preparar las notificaciones del ticket id={}", activity.ticketId(), e);
        }
    }

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onBagAlert(pe.edu.utp.tickets.bags.BagAlert alert) {
        try {
            planner.prepareBagAlert(alert).forEach(sender::deliver);
        } catch (RuntimeException e) {
            log.error("No se pudo preparar el aviso de la bolsa id={}", alert.bagId(), e);
        }
    }

    /** Retries failed e-mails (for example, the SMTP server was down) up to app.mail.max-attempts. */
    @Scheduled(initialDelayString = "${app.mail.retry-delay:PT2M}", fixedDelayString = "${app.mail.retry-delay:PT2M}")
    public void retryFailed() {
        if (!settings.enabled()) {
            return;
        }
        var failed = notifications.findTop50ByStatusAndAttemptsLessThanOrderByIdAsc(
                NotificationStatus.FALLIDO, settings.maxAttempts());
        if (!failed.isEmpty()) {
            log.info("Reintentando {} correos fallidos", failed.size());
        }
        failed.forEach(n -> sender.deliver(n.getId()));
    }
}
