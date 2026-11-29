package pe.edu.utp.tickets.notification;

import pe.edu.utp.tickets.ticket.TicketStatus;

/**
 * Something happened to a ticket that people should hear about. Published by
 * {@code TicketService} and handled only after the transaction commits, so a mail
 * server problem never rolls back the ticket change.
 *
 * @param previousStatus only for {@link Type#STATUS_CHANGED}
 * @param commentId      only for {@link Type#COMMENTED}
 */
public record TicketActivity(long ticketId, long actorId, Type type, TicketStatus previousStatus, Long commentId) {

    public enum Type {
        CREATED,
        STATUS_CHANGED,
        ASSIGNED,
        COMMENTED
    }

    public static TicketActivity created(long ticketId, long actorId) {
        return new TicketActivity(ticketId, actorId, Type.CREATED, null, null);
    }

    public static TicketActivity statusChanged(long ticketId, long actorId, TicketStatus previous) {
        return new TicketActivity(ticketId, actorId, Type.STATUS_CHANGED, previous, null);
    }

    public static TicketActivity assigned(long ticketId, long actorId) {
        return new TicketActivity(ticketId, actorId, Type.ASSIGNED, null, null);
    }

    public static TicketActivity commented(long ticketId, long actorId, long commentId) {
        return new TicketActivity(ticketId, actorId, Type.COMMENTED, null, commentId);
    }
}
