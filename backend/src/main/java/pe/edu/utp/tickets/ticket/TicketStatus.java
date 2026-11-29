package pe.edu.utp.tickets.ticket;

import java.util.EnumSet;
import java.util.Set;

public enum TicketStatus {
    ABIERTO,
    EN_PROCESO,
    EN_ESPERA,
    RESUELTO,
    /** Final: a cancelled ticket can never change status again. Only reachable through the cancel action. */
    CANCELADO;

    /** Statuses that no longer need work; everything else counts as an active ticket. */
    public static final Set<TicketStatus> CLOSED = EnumSet.of(RESUELTO, CANCELADO);

    public boolean isFinal() {
        return this == CANCELADO;
    }
}
