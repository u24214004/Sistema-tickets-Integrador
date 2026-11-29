package pe.edu.utp.tickets.notification;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import org.apache.commons.lang3.StringUtils;
import pe.edu.utp.tickets.auth.AppUser;
import pe.edu.utp.tickets.bags.HourBag;
import pe.edu.utp.tickets.ticket.Ticket;

/** One e-mail to one person about one ticket, with its delivery outcome. */
@Entity
@Table(name = "notifications")
public class Notification {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Null for e-mails about a company's hour bag. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "ticket_id", updatable = false)
    private Ticket ticket;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "bag_id", updatable = false)
    private HourBag bag;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "recipient_id", nullable = false, updatable = false)
    private AppUser recipient;

    @Column(name = "recipient_email", nullable = false, updatable = false, length = 150)
    private String recipientEmail;

    @Column(nullable = false, updatable = false, length = 30)
    private String kind;

    @Column(nullable = false, updatable = false)
    private String subject;

    @Column(nullable = false, updatable = false, columnDefinition = "TEXT")
    private String body;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private NotificationStatus status;

    @Column(nullable = false)
    private int attempts;

    @Column(name = "last_error", length = 500)
    private String lastError;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "sent_at")
    private Instant sentAt;

    protected Notification() {
    }

    public Notification(Ticket ticket, AppUser recipient, String kind, String subject, String body,
                        NotificationStatus status) {
        this.ticket = ticket;
        this.recipient = recipient;
        this.recipientEmail = recipient.getEmail();
        this.kind = kind;
        this.subject = subject;
        this.body = body;
        this.status = status;
        this.createdAt = Instant.now();
    }

    public static Notification aboutBag(HourBag bag, AppUser recipient, String kind, String subject, String body,
                                        NotificationStatus status) {
        var notification = new Notification(null, recipient, kind, subject, body, status);
        notification.bag = bag;
        return notification;
    }

    public void markSent() {
        this.attempts++;
        this.status = NotificationStatus.ENVIADO;
        this.sentAt = Instant.now();
        this.lastError = null;
    }

    public void markFailed(String error) {
        this.attempts++;
        this.status = NotificationStatus.FALLIDO;
        this.lastError = StringUtils.abbreviate(error, 500);
    }

    public Long getId() {
        return id;
    }

    public Ticket getTicket() {
        return ticket;
    }

    public HourBag getBag() {
        return bag;
    }

    public AppUser getRecipient() {
        return recipient;
    }

    public String getRecipientEmail() {
        return recipientEmail;
    }

    public String getKind() {
        return kind;
    }

    public String getSubject() {
        return subject;
    }

    public String getBody() {
        return body;
    }

    public NotificationStatus getStatus() {
        return status;
    }

    public int getAttempts() {
        return attempts;
    }

    public String getLastError() {
        return lastError;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getSentAt() {
        return sentAt;
    }
}
