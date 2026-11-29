package pe.edu.utp.tickets.dashboard;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * Everything the home page shows, already scoped to what the user may see. Internal-only
 * sections ({@code workload}, {@code openByCompany}, {@code assignedToMe}, {@code unassignedOpen})
 * are empty or null for clients.
 */
public record DashboardView(
        long total,
        List<Count> byStatus,
        List<Count> bySeverity,
        List<DayCount> createdPerDay,
        Double averageResolutionHours,
        long resolvedMeasured,
        Long assignedToMe,
        Long unassignedOpen,
        List<NamedCount> workload,
        List<NamedCount> openByCompany,
        List<Activity> recentActivity,
        long minutesThisMonth
) {

    /** @param key enum name, e.g. ABIERTO or CRITICA */
    public record Count(String key, long count) {}

    /** @param date calendar day in America/Lima */
    public record DayCount(LocalDate date, long count) {}

    /** @param id user or company id; null for the "Sin asignar" row */
    public record NamedCount(Long id, String name, long count) {}

    public record Activity(
            long ticketId,
            String ticketCode,
            String ticketTitle,
            String action,
            String detail,
            String actorName,
            Instant occurredAt
    ) {}
}
