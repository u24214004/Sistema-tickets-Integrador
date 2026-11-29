package pe.edu.utp.tickets.ticket;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import jakarta.persistence.criteria.Predicate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pe.edu.utp.tickets.api.ApiException;
import pe.edu.utp.tickets.auth.AppUser;
import pe.edu.utp.tickets.auth.Role;
import pe.edu.utp.tickets.auth.UserRepository;
import pe.edu.utp.tickets.company.Company;
import pe.edu.utp.tickets.company.CompanyRepository;
import pe.edu.utp.tickets.notification.TicketActivity;

@Service
@Transactional(readOnly = true)
public class TicketService {

    private static final Logger log = LoggerFactory.getLogger(TicketService.class);

    private final TicketRepository tickets;
    private final CompanyRepository companies;
    private final EventRepository events;
    private final UserRepository users;
    private final ApplicationEventPublisher activity;
    private final CommentRepository comments;

    public TicketService(
            TicketRepository tickets,
            CompanyRepository companies,
            EventRepository events,
            UserRepository users,
            ApplicationEventPublisher activity,
            CommentRepository comments
    ) {
        this.tickets = tickets;
        this.companies = companies;
        this.events = events;
        this.users = users;
        this.activity = activity;
        this.comments = comments;
    }

    @Transactional
    public TicketDtos.View create(AppUser actor, TicketDtos.CreateRequest request) {
        Long companyId;
        if (actor.getRole() == Role.CLIENTE) {
            companyId = actor.getCompany().getId();
            if (request.companyId() != null && !request.companyId().equals(companyId)) {
                throw new ApiException(HttpStatus.FORBIDDEN, "Solo puedes crear tickets para tu empresa");
            }
        } else {
            companyId = request.companyId();
            if (companyId == null) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "Selecciona una empresa");
            }
        }

        Company company = companies.findById(companyId)
                .orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST, "Empresa no disponible"));

        Ticket ticket = tickets.save(new Ticket(company, actor, request.title(), request.description(), request.severity()));
        events.save(TicketEvent.created(ticket, actor));
        activity.publishEvent(TicketActivity.created(ticket.getId(), actor.getId()));

        log.info("Ticket creado id={} empresa_id={} actor_id={}", ticket.getId(), companyId, actor.getId());
        return TicketDtos.View.of(ticket);
    }

    @Transactional
    public TicketDtos.View update(AppUser actor, long id, TicketDtos.UpdateRequest request) {
        Ticket ticket = tickets.findById(id).orElseThrow(TicketService::notFound);

        if (actor.getRole() == Role.CLIENTE && !Objects.equals(actor.getCompany().getId(), ticket.getCompany().getId())) {
            throw notFound();
        }

        if (actor.getRole() == Role.CLIENTE && request.status() != ticket.getStatus()) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Solo el equipo interno puede cambiar el estado");
        }

        if (ticket.getStatus().isFinal()) {
            throw finalConflict(ticket);
        }
        if (request.status() == TicketStatus.CANCELADO) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Para cancelar un ticket usa la opción Cancelar ticket");
        }
        if (request.status() == TicketStatus.CERRADO) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "El ticket lo cierra el cliente al confirmar la solución");
        }

        Long companyId = request.companyId() != null ? request.companyId() : ticket.getCompany().getId();
        if (actor.getRole() == Role.CLIENTE) {
            if (!Objects.equals(companyId, actor.getCompany().getId())) {
                throw new ApiException(HttpStatus.FORBIDDEN, "Solo puedes editar tickets de tu empresa");
            }
        } else {
            if (companyId == null) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "Selecciona una empresa");
            }
        }

        Company company = ticket.getCompany();
        if (actor.getRole() != Role.CLIENTE) {
            company = companies.findById(companyId)
                    .orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST, "Empresa no disponible"));
        }

        var before = new Snapshot(ticket);
        ticket.update(company, request.title(), request.description(), request.severity(), request.status());
        recordChanges(actor, ticket, before);
        log.info("Ticket actualizado id={} empresa_id={} actor_id={} status={}", ticket.getId(), company.getId(), actor.getId(), request.status());

        return TicketDtos.View.of(ticket);
    }

    @Transactional
    public TicketDtos.View assign(AppUser actor, long id, TicketDtos.AssignRequest request) {
        if (actor.getRole() != Role.INTERNO) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Solo el equipo interno puede asignar tickets");
        }
        Ticket ticket = tickets.findById(id).orElseThrow(TicketService::notFound);
        if (ticket.getStatus().isFinal()) {
            throw finalConflict(ticket);
        }

        AppUser assignee = null;
        if (request.assigneeId() != null) {
            assignee = users.findById(request.assigneeId())
                    .filter(u -> u.getRole() == Role.INTERNO && u.isActive())
                    .orElseThrow(() -> new ApiException(
                            HttpStatus.BAD_REQUEST, "El responsable debe ser un usuario activo del equipo interno"));
        }

        Long previousId = ticket.getAssignee() == null ? null : ticket.getAssignee().getId();
        Long newId = assignee == null ? null : assignee.getId();
        if (!Objects.equals(previousId, newId)) {
            ticket.assignTo(assignee);
            events.save(TicketEvent.assigned(ticket, actor, assignee));
            activity.publishEvent(TicketActivity.assigned(ticket.getId(), actor.getId()));
            log.info("Ticket asignado id={} responsable_id={} actor_id={}", ticket.getId(), newId, actor.getId());
        }
        return TicketDtos.View.of(ticket);
    }

    /**
     * Moves a ticket to CANCELADO, a final status. Only the internal team may do it; the ticket,
     * its comments, hours and history are kept, and who cancelled it and when is recorded.
     */
    @Transactional
    public TicketDtos.View cancel(AppUser actor, long id) {
        if (actor.getRole() != Role.INTERNO) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Solo el equipo interno puede cancelar tickets");
        }
        Ticket ticket = tickets.findById(id).orElseThrow(TicketService::notFound);
        if (ticket.getStatus().isFinal()) {
            throw finalConflict(ticket);
        }

        TicketStatus previous = ticket.getStatus();
        ticket.cancel(actor);
        events.save(TicketEvent.statusChanged(ticket, actor, previous, ticket.getStatus()));
        activity.publishEvent(TicketActivity.statusChanged(ticket.getId(), actor.getId(), previous));
        log.info("Ticket cancelado id={} estado_anterior={} actor_id={}", ticket.getId(), previous, actor.getId());
        return TicketDtos.View.of(ticket);
    }

    /** The client confirms the solution of a RESUELTO ticket of their company; CERRADO is final. */
    @Transactional
    public TicketDtos.View close(AppUser actor, long id) {
        Ticket ticket = resolvedTicketOfClient(actor, id, "Solo el cliente puede confirmar la solución");
        ticket.close(actor);
        events.save(TicketEvent.statusChanged(ticket, actor, TicketStatus.RESUELTO, ticket.getStatus()));
        activity.publishEvent(TicketActivity.statusChanged(ticket.getId(), actor.getId(), TicketStatus.RESUELTO));
        log.info("Ticket cerrado por el cliente id={} actor_id={}", ticket.getId(), actor.getId());
        return TicketDtos.View.of(ticket);
    }

    /**
     * The client reports that the solution did not work: the ticket goes back to EN_PROCESO and
     * the reason is kept as a public comment so the team reads it in the conversation.
     */
    @Transactional
    public TicketDtos.View reopen(AppUser actor, long id, TicketDtos.ReopenRequest request) {
        Ticket ticket = resolvedTicketOfClient(actor, id, "Solo el cliente puede indicar que el problema sigue");
        ticket.reopen();
        events.save(TicketEvent.statusChanged(ticket, actor, TicketStatus.RESUELTO, ticket.getStatus()));
        var comment = comments.save(new TicketComment(ticket, actor, request.reason(), false));
        events.save(TicketEvent.commented(ticket, actor));
        activity.publishEvent(TicketActivity.statusChanged(ticket.getId(), actor.getId(), TicketStatus.RESUELTO));
        activity.publishEvent(TicketActivity.commented(ticket.getId(), actor.getId(), comment.getId()));
        log.info("Ticket reabierto por el cliente id={} actor_id={}", ticket.getId(), actor.getId());
        return TicketDtos.View.of(ticket);
    }

    private Ticket resolvedTicketOfClient(AppUser actor, long id, String forbidden) {
        if (actor.getRole() != Role.CLIENTE) {
            throw new ApiException(HttpStatus.FORBIDDEN, forbidden);
        }
        Ticket ticket = visibleTicket(actor, id);
        if (ticket.getStatus().isFinal()) {
            throw finalConflict(ticket);
        }
        if (ticket.getStatus() != TicketStatus.RESUELTO) {
            throw new ApiException(HttpStatus.CONFLICT, "El ticket aún no está resuelto");
        }
        return ticket;
    }

    public TicketDtos.View detail(AppUser actor, long id) {
        return TicketDtos.View.of(visibleTicket(actor, id));
    }

    /** Chronological history of a ticket, with the same visibility rules as its detail. */
    public List<TicketDtos.EventView> history(AppUser actor, long id) {
        Ticket ticket = visibleTicket(actor, id);
        return events.findByTicketIdOrderByOccurredAtAscIdAsc(ticket.getId())
                .stream()
                .map(TicketDtos.EventView::of)
                .toList();
    }

    /** Conversation of a ticket; clients never receive internal notes. */
    public List<TicketDtos.CommentView> comments(AppUser actor, long id) {
        Ticket ticket = visibleTicket(actor, id);
        var list = actor.getRole() == Role.CLIENTE
                ? comments.findByTicketIdAndInternalFalseOrderByCreatedAtAscIdAsc(ticket.getId())
                : comments.findByTicketIdOrderByCreatedAtAscIdAsc(ticket.getId());
        return list.stream().map(TicketDtos.CommentView::of).toList();
    }

    @Transactional
    public TicketDtos.CommentView addComment(AppUser actor, long id, TicketDtos.CommentRequest request) {
        Ticket ticket = visibleTicket(actor, id);
        if (request.internal() && actor.getRole() != Role.INTERNO) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Solo el equipo interno puede escribir notas internas");
        }
        var comment = comments.save(new TicketComment(ticket, actor, request.body(), request.internal()));
        if (!comment.isInternal()) {
            events.save(TicketEvent.commented(ticket, actor));
        }
        activity.publishEvent(TicketActivity.commented(ticket.getId(), actor.getId(), comment.getId()));
        log.info("Comentario agregado ticket_id={} actor_id={} interno={}", ticket.getId(), actor.getId(),
                comment.isInternal());
        return TicketDtos.CommentView.of(comment);
    }

    /** The ticket if the actor may see it; 404 otherwise (also for other companies, to not reveal it exists). */
    public Ticket requireVisible(AppUser actor, long id) {
        return visibleTicket(actor, id);
    }

    private Ticket visibleTicket(AppUser actor, long id) {
        Ticket ticket = tickets.findById(id).orElseThrow(TicketService::notFound);
        if (actor.getRole() == Role.CLIENTE && !Objects.equals(actor.getCompany().getId(), ticket.getCompany().getId())) {
            throw notFound();
        }
        return ticket;
    }

    public TicketDtos.PageView list(AppUser actor, int page, int size, TicketStatus status, Severity severity) {
        return list(actor, page, size, status, severity, null);
    }

    /**
     * @param assignee {@code "me"} for tickets assigned to the actor, {@code "none"} for unassigned
     *                 tickets, or {@code null} for no filter.
     */
    public TicketDtos.PageView list(
            AppUser actor, int page, int size, TicketStatus status, Severity severity, String assignee
    ) {
        if (page < 0 || size < 1 || size > 50) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Paginación inválida");
        }

        var pageable = PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt", "id"));
        var spec = scope(actor, status, severity).and(assigneeFilter(actor, assignee));
        return TicketDtos.PageView.of(tickets.findAll(spec, pageable));
    }

    public List<TicketDtos.View> reportRows(AppUser actor, TicketStatus status, Severity severity, int limit) {
        var page = PageRequest.of(0, limit + 1, Sort.by(Sort.Direction.DESC, "createdAt", "id"));
        var rows = tickets.findAll(scope(actor, status, severity), page).getContent();

        if (rows.size() > limit) {
            throw new ApiException(
                    HttpStatus.PAYLOAD_TOO_LARGE,
                    "El reporte supera el límite de " + limit + " tickets. Aplica filtros para reducir los resultados."
            );
        }

        return rows.stream().map(TicketDtos.View::of).toList();
    }

    public TicketDtos.Summary summary(AppUser actor) {
        return new TicketDtos.Summary(
                tickets.count(scope(actor, null, null)),
                tickets.count(scope(actor, TicketStatus.ABIERTO, null)),
                tickets.count(scope(actor, TicketStatus.EN_PROCESO, null)),
                tickets.count(scope(actor, TicketStatus.RESUELTO, null))
                        + tickets.count(scope(actor, TicketStatus.CERRADO, null))
        );
    }

    private static Specification<Ticket> scope(AppUser actor, TicketStatus status, Severity severity) {
        return (root, query, cb) -> {
            var filters = new ArrayList<Predicate>();
            if (actor.getRole() == Role.CLIENTE) {
                filters.add(cb.equal(root.get("company").get("id"), actor.getCompany().getId()));
            }
            if (status != null) {
                filters.add(cb.equal(root.get("status"), status));
            }
            if (severity != null) {
                filters.add(cb.equal(root.get("severity"), severity));
            }
            return cb.and(filters.toArray(Predicate[]::new));
        };
    }

    private static Specification<Ticket> assigneeFilter(AppUser actor, String assignee) {
        if (assignee == null || assignee.isBlank()) {
            return (root, query, cb) -> cb.conjunction();
        }
        return switch (assignee) {
            case "me" -> (root, query, cb) -> cb.equal(root.get("assignee").get("id"), actor.getId());
            case "none" -> (root, query, cb) -> cb.isNull(root.get("assignee"));
            default -> throw new ApiException(HttpStatus.BAD_REQUEST, "Filtro de responsable inválido");
        };
    }

    private void recordChanges(AppUser actor, Ticket ticket, Snapshot before) {
        if (before.status() != ticket.getStatus()) {
            events.save(TicketEvent.statusChanged(ticket, actor, before.status(), ticket.getStatus()));
            activity.publishEvent(TicketActivity.statusChanged(ticket.getId(), actor.getId(), before.status()));
        }

        var fields = new ArrayList<String>();
        if (!Objects.equals(before.companyId(), ticket.getCompany().getId())) fields.add("empresa");
        if (!Objects.equals(before.title(), ticket.getTitle())) fields.add("asunto");
        if (!Objects.equals(before.description(), ticket.getDescription())) fields.add("descripcion");
        if (before.severity() != ticket.getSeverity()) fields.add("severidad");
        if (!fields.isEmpty()) {
            events.save(TicketEvent.edited(ticket, actor, fields));
        }
    }

    private record Snapshot(Long companyId, String title, String description, Severity severity, TicketStatus status) {
        Snapshot(Ticket t) {
            this(t.getCompany().getId(), t.getTitle(), t.getDescription(), t.getSeverity(), t.getStatus());
        }
    }

    private static ApiException finalConflict(Ticket ticket) {
        String state = ticket.getStatus() == TicketStatus.CERRADO ? "cerrado" : "cancelado";
        return new ApiException(HttpStatus.CONFLICT, "El ticket está " + state + " y ya no se puede modificar");
    }

    private static ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "Ticket no encontrado");
    }
}
