package pe.edu.utp.tickets.notification;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.thymeleaf.ITemplateEngine;
import org.thymeleaf.context.Context;
import pe.edu.utp.tickets.auth.AppUser;
import pe.edu.utp.tickets.auth.Role;
import pe.edu.utp.tickets.auth.UserRepository;
import pe.edu.utp.tickets.report.ReportLabels;
import pe.edu.utp.tickets.ticket.Ticket;
import pe.edu.utp.tickets.ticket.TicketRepository;

/**
 * Decides who hears about a ticket activity, renders each e-mail and stores it. Sending is
 * done afterwards by {@link NotificationSender}, outside this transaction.
 *
 * <ul>
 *   <li>Creation: the requester (confirmation) and every internal user except the author.</li>
 *   <li>Status change: the requester and the responsible, except the author.</li>
 *   <li>Assignment: the new responsible and the requester, except the author.</li>
 * </ul>
 */
@Service
public class NotificationPlanner {

    static final String TEMPLATE = "mail/ticket-notification";

    private static final Logger log = LoggerFactory.getLogger(NotificationPlanner.class);

    private final TicketRepository tickets;
    private final UserRepository users;
    private final NotificationRepository notifications;
    private final ITemplateEngine templates;
    private final MailSettings settings;

    public NotificationPlanner(
            TicketRepository tickets,
            UserRepository users,
            NotificationRepository notifications,
            ITemplateEngine templates,
            MailSettings settings
    ) {
        this.tickets = tickets;
        this.users = users;
        this.notifications = notifications;
        this.templates = templates;
        this.settings = settings;
    }

    /** @return ids of the notifications that must be sent now (none when mail is disabled) */
    @Transactional
    public List<Long> prepare(TicketActivity activity) {
        Ticket ticket = tickets.findById(activity.ticketId()).orElse(null);
        if (ticket == null) {
            log.warn("Notificación descartada: ticket id={} no existe", activity.ticketId());
            return List.of();
        }

        var status = settings.enabled() ? NotificationStatus.PENDIENTE : NotificationStatus.OMITIDO;
        var pending = new ArrayList<Long>();
        for (Message message : messagesFor(activity, ticket)) {
            var saved = notifications.save(new Notification(
                    ticket,
                    message.recipient(),
                    activity.type().name(),
                    message.subject(),
                    render(ticket, message),
                    status
            ));
            if (status == NotificationStatus.PENDIENTE) {
                pending.add(saved.getId());
            }
        }
        log.debug("Actividad {} del ticket id={}: {} notificaciones ({})",
                activity.type(), ticket.getId(), pending.size(), status);
        return pending;
    }

    List<Message> messagesFor(TicketActivity activity, Ticket ticket) {
        var recipients = new LinkedHashMap<Long, Message>();
        AppUser requester = ticket.getRequester();
        AppUser assignee = ticket.getAssignee();
        String code = ticket.getCode();
        String status = ReportLabels.status(ticket.getStatus());

        switch (activity.type()) {
            case CREATED -> {
                add(recipients, activity, requester, true,
                        "[" + code + "] Recibimos tu solicitud",
                        "Recibimos tu solicitud",
                        "Registramos tu ticket y el equipo de soporte lo revisará pronto.");
                for (AppUser internal : users.findByRoleOrderByName(Role.INTERNO)) {
                    add(recipients, activity, internal, false,
                            "[" + code + "] Nuevo ticket de " + ticket.getCompany().getName(),
                            "Nuevo ticket en la bandeja",
                            requester.getName() + " registró un ticket de severidad "
                                    + ReportLabels.severity(ticket.getSeverity()).toLowerCase() + ".");
                }
            }
            case STATUS_CHANGED -> {
                String previous = activity.previousStatus() == null
                        ? "" : " de " + ReportLabels.status(activity.previousStatus());
                String text = "El estado del ticket cambió" + previous + " a " + status + ".";
                add(recipients, activity, requester, false,
                        "[" + code + "] Estado actualizado: " + status, "Tu ticket cambió de estado", text);
                add(recipients, activity, assignee, false,
                        "[" + code + "] Estado actualizado: " + status, "Un ticket a tu cargo cambió de estado", text);
            }
            case ASSIGNED -> {
                if (assignee != null) {
                    add(recipients, activity, assignee, false,
                            "[" + code + "] Se te asignó un ticket",
                            "Tienes un nuevo ticket a cargo",
                            "Eres el responsable de atender este ticket.");
                    add(recipients, activity, requester, false,
                            "[" + code + "] Tu ticket ya tiene responsable",
                            "Tu ticket ya tiene responsable",
                            assignee.getName() + " atenderá tu solicitud.");
                }
            }
        }
        return List.copyOf(recipients.values());
    }

    private static void add(Map<Long, Message> recipients, TicketActivity activity, AppUser user,
                            boolean includeAuthor, String subject, String headline, String text) {
        if (user == null || recipients.containsKey(user.getId())) {
            return;
        }
        if (!includeAuthor && Objects.equals(user.getId(), activity.actorId())) {
            return;
        }
        recipients.put(user.getId(), new Message(user, subject, headline, text));
    }

    private String render(Ticket ticket, Message message) {
        var context = new Context();
        context.setVariable("recipientName", message.recipient().getName());
        context.setVariable("headline", message.headline());
        context.setVariable("text", message.text());
        context.setVariable("code", ticket.getCode());
        context.setVariable("title", ticket.getTitle());
        context.setVariable("company", ticket.getCompany().getName());
        context.setVariable("severity", ReportLabels.severity(ticket.getSeverity()));
        context.setVariable("status", ReportLabels.status(ticket.getStatus()));
        context.setVariable("assignee", ticket.getAssignee() == null ? "Sin asignar" : ticket.getAssignee().getName());
        context.setVariable("link", ticketLink(ticket));
        return templates.process(TEMPLATE, context);
    }

    /** Opens the ticket detail directly (the frontend routes with the URL hash). */
    String ticketLink(Ticket ticket) {
        String base = settings.baseUrl() == null ? "" : settings.baseUrl().replaceAll("/+$", "");
        return base + "/#/tickets/" + ticket.getId();
    }

    record Message(AppUser recipient, String subject, String headline, String text) {}
}
