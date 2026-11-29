package pe.edu.utp.tickets.ticket;

import java.time.Instant;
import java.time.ZoneId;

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
import org.hibernate.annotations.Formula;
import pe.edu.utp.tickets.auth.AppUser;
import pe.edu.utp.tickets.company.Company;

@Entity
@Table(name = "tickets")
public class Ticket {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "company_id", nullable = false)
    private Company company;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "requester_id", nullable = false)
    private AppUser requester;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "assignee_id")
    private AppUser assignee;

    @Column(nullable = false, length = 150)
    private String title;

    @Column(nullable = false, length = 4000)
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Severity severity;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private TicketStatus status;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "cancelled_by")
    private AppUser cancelledBy;

    @Column(name = "cancelled_at")
    private Instant cancelledAt;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "closed_by")
    private AppUser closedBy;

    @Column(name = "closed_at")
    private Instant closedAt;

    @Formula("(select coalesce(sum(te.minutes), 0) from time_entries te where te.ticket_id = id)")
    private int loggedMinutes;

    protected Ticket() {
    }

    public Ticket(Company company, AppUser requester, String title, String description, Severity severity) {
        this.company = company;
        this.requester = requester;
        this.title = StringUtils.normalizeSpace(title);
        this.description = StringUtils.strip(description);
        this.severity = severity;
        this.status = TicketStatus.ABIERTO;
        this.createdAt = Instant.now();
    }

    public Long getId() {
        return id;
    }

    public String getCode() {
        int year = createdAt.atZone(ZoneId.of("America/Lima")).getYear();
        return "TC-" + year + "-" + String.format("%05d", id);
    }

    public Company getCompany() {
        return company;
    }

    public AppUser getRequester() {
        return requester;
    }

    public AppUser getAssignee() {
        return assignee;
    }

    public void assignTo(AppUser assignee) {
        this.assignee = assignee;
    }

    public String getTitle() {
        return title;
    }

    public String getDescription() {
        return description;
    }

    public Severity getSeverity() {
        return severity;
    }

    public TicketStatus getStatus() {
        return status;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public AppUser getCancelledBy() {
        return cancelledBy;
    }

    public Instant getCancelledAt() {
        return cancelledAt;
    }

    /** Moves the ticket to the final CANCELADO status; comments, hours and history stay untouched. */
    public void cancel(AppUser actor) {
        if (status.isFinal()) {
            throw new IllegalStateException("El ticket ya está en un estado final");
        }
        this.status = TicketStatus.CANCELADO;
        this.cancelledBy = actor;
        this.cancelledAt = Instant.now();
    }

    public AppUser getClosedBy() {
        return closedBy;
    }

    public Instant getClosedAt() {
        return closedAt;
    }

    /** The client confirmed the solution: RESUELTO moves to the final CERRADO status. */
    public void close(AppUser actor) {
        if (status != TicketStatus.RESUELTO) {
            throw new IllegalStateException("Solo se cierra un ticket resuelto");
        }
        this.status = TicketStatus.CERRADO;
        this.closedBy = actor;
        this.closedAt = Instant.now();
    }

    /** The client reports the solution did not work: RESUELTO goes back to EN_PROCESO. */
    public void reopen() {
        if (status != TicketStatus.RESUELTO) {
            throw new IllegalStateException("Solo se reabre un ticket resuelto");
        }
        this.status = TicketStatus.EN_PROCESO;
    }

    public int getLoggedMinutes() {
        return loggedMinutes;
    }

    public void update(Company company, String title, String description, Severity severity, TicketStatus status) {
        if (this.status.isFinal() || status.isFinal()) {
            throw new IllegalStateException("Cancelar y cerrar solo se registran con cancel() y close()");
        }
        this.company = company;
        this.title = StringUtils.normalizeSpace(title);
        this.description = StringUtils.strip(description);
        this.severity = severity;
        this.status = status;
    }
}
