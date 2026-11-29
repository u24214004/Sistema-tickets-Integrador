package pe.edu.utp.tickets.ticket;

import java.util.EnumSet;
import java.util.Set;

public enum TicketStatus {
    ABIERTO,
    EN_PROCESO,
    EN_ESPERA,
    RESUELTO,
    /** Final: a cancelled ticket can never change status again. Only reachable through the cancel action. */
    CANCELADO,
    /** Final: the client confirmed the solution of a RESUELTO ticket. Only reachable through the close action. */
    CERRADO;

    /** Statuses that no longer need work; everything else counts as an active ticket. */
    public static final Set<TicketStatus> CLOSED = EnumSet.of(RESUELTO, CANCELADO, CERRADO);

    /** Tickets whose problem was solved: resolved by the team, whether or not the client confirmed it yet. */
    public static final Set<TicketStatus> SOLVED = EnumSet.of(RESUELTO, CERRADO);

    public boolean isFinal() {
        return this == CANCELADO || this == CERRADO;
    }
}
