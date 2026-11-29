package pe.edu.utp.tickets.notification;

import pe.edu.utp.tickets.ticket.TicketStatus;

/**
 * Something happened to a ticket that people should hear about. Published by
 * {@code TicketService} and handled only after the transaction commits, so a mail
 * server problem never rolls back the ticket change.
 *
 * @param previousStatus only for {@link Type#STATUS_CHANGED}
 */
public record TicketActivity(long ticketId, long actorId, Type type, TicketStatus previousStatus) {

    public enum Type {
        CREATED,
        STATUS_CHANGED,
        ASSIGNED
    }

    public static TicketActivity created(long ticketId, long actorId) {
        return new TicketActivity(ticketId, actorId, Type.CREATED, null);
    }

    public static TicketActivity statusChanged(long ticketId, long actorId, TicketStatus previous) {
        return new TicketActivity(ticketId, actorId, Type.STATUS_CHANGED, previous);
    }

    public static TicketActivity assigned(long ticketId, long actorId) {
        return new TicketActivity(ticketId, actorId, Type.ASSIGNED, null);
    }
}
