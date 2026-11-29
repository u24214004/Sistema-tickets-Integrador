package pe.edu.utp.tickets.ticket;

import java.time.Instant;
import java.util.List;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import pe.edu.utp.tickets.auth.AppUser;

@Entity
@Table(name = "ticket_events")
public class TicketEvent {

    public static final String CREATED = "CREACION";
    public static final String STATUS_CHANGED = "CAMBIO_ESTADO";
    public static final String EDITED = "EDICION";
    public static final String ASSIGNED = "ASIGNACION";
    /** Only public comments are recorded: internal notes must not show up in the client's history. */
    public static final String COMMENTED = "COMENTARIO";
    public static final String HOURS_LOGGED = "HORAS_REGISTRADAS";
    public static final String HOURS_CORRECTED = "HORAS_CORREGIDAS";
    public static final String HOURS_DELETED = "HORAS_ELIMINADAS";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "ticket_id", nullable = false, updatable = false)
    private Ticket ticket;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "actor_id", nullable = false, updatable = false)
    private AppUser actor;

    @Column(nullable = false, updatable = false, length = 50)
    private String action;

    @Column(updatable = false, length = 500)
    private String detail;

    @Column(name = "occurred_at", nullable = false, updatable = false)
    private Instant occurredAt;

    protected TicketEvent() {
    }

    private TicketEvent(Ticket ticket, AppUser actor, String action, String detail) {
        this.ticket = ticket;
        this.actor = actor;
        this.action = action;
        this.detail = detail;
        this.occurredAt = Instant.now();
    }

    public static TicketEvent created(Ticket ticket, AppUser actor) {
        return new TicketEvent(ticket, actor, CREATED, null);
    }

    public static TicketEvent statusChanged(Ticket ticket, AppUser actor, TicketStatus from, TicketStatus to) {
        return new TicketEvent(ticket, actor, STATUS_CHANGED, from + " -> " + to);
    }

    public static TicketEvent assigned(Ticket ticket, AppUser actor, AppUser assignee) {
        return new TicketEvent(ticket, actor, ASSIGNED, assignee == null ? "Sin asignar" : assignee.getName());
    }

    /** @param detail hours (and consultant when someone else did the work), e.g. "1.5 h · Lucía Ramos" */
    public static TicketEvent hours(Ticket ticket, AppUser actor, String action, String detail) {
        return new TicketEvent(ticket, actor, action, detail);
    }

    public static TicketEvent commented(Ticket ticket, AppUser actor) {
        return new TicketEvent(ticket, actor, COMMENTED, null);
    }

    public static TicketEvent edited(Ticket ticket, AppUser actor, List<String> fields) {
        return new TicketEvent(ticket, actor, EDITED, String.join(", ", fields));
    }

    public Long getId() {
        return id;
    }

    public Ticket getTicket() {
        return ticket;
    }

    public AppUser getActor() {
        return actor;
    }

    public String getAction() {
        return action;
    }

    public String getDetail() {
        return detail;
    }

    public Instant getOccurredAt() {
        return occurredAt;
    }
}
