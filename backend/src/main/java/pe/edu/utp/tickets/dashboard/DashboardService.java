package pe.edu.utp.tickets.dashboard;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pe.edu.utp.tickets.auth.AppUser;
import pe.edu.utp.tickets.auth.Role;
import pe.edu.utp.tickets.auth.UserRepository;
import pe.edu.utp.tickets.ticket.Severity;
import pe.edu.utp.tickets.ticket.TicketEvent;
import pe.edu.utp.tickets.ticket.TicketStatus;

/**
 * Aggregates for the home page. Every query goes through {@link #scoped}, which adds the
 * company filter for clients, so a client never sees numbers from another company.
 */
@Service
@Transactional(readOnly = true)
public class DashboardService {

    static final ZoneId LIMA = ZoneId.of("America/Lima");
    static final int TREND_DAYS = 14;
    private static final int RECENT_LIMIT = 8;

    private final EntityManager em;
    private final UserRepository users;

    public DashboardService(EntityManager em, UserRepository users) {
        this.em = em;
        this.users = users;
    }

    public DashboardView overview(AppUser actor) {
        boolean internal = actor.getRole() == Role.INTERNO;

        var byStatus = countBy(actor, "t.status", TicketStatus.class);
        var bySeverity = countBy(actor, "t.severity", Severity.class);
        long total = byStatus.values().stream().mapToLong(Long::longValue).sum();

        var resolution = resolutionHours(actor);
        double[] hours = resolution.stream().mapToDouble(Double::doubleValue).toArray();
        Double average = hours.length == 0 ? null : round1(java.util.Arrays.stream(hours).average().orElse(0));

        return new DashboardView(
                total,
                toCounts(byStatus),
                toCounts(bySeverity),
                createdPerDay(actor),
                average,
                hours.length,
                internal ? assignedToMe(actor) : null,
                internal ? unassignedOpen() : null,
                internal ? workload() : List.of(),
                internal ? openByCompany() : List.of(),
                recentActivity(actor),
                minutesThisMonth(actor)
        );
    }

    private <E extends Enum<E>> Map<E, Long> countBy(AppUser actor, String field, Class<E> type) {
        var counts = new EnumMap<E, Long>(type);
        for (E value : type.getEnumConstants()) {
            counts.put(value, 0L);
        }
        var query = scoped(actor, "select " + field + ", count(t) from Ticket t where 1 = 1",
                " group by " + field, Object[].class);
        for (Object[] row : query.getResultList()) {
            counts.put(type.cast(row[0]), (Long) row[1]);
        }
        return counts;
    }

    private List<DashboardView.DayCount> createdPerDay(AppUser actor) {
        LocalDate today = LocalDate.now(LIMA);
        LocalDate first = today.minusDays(TREND_DAYS - 1L);
        var days = new LinkedHashMap<LocalDate, Long>();
        for (LocalDate d = first; !d.isAfter(today); d = d.plusDays(1)) {
            days.put(d, 0L);
        }
        var query = scoped(actor, "select t.createdAt from Ticket t where t.createdAt >= :from", "", Instant.class);
        query.setParameter("from", first.atStartOfDay(LIMA).toInstant());
        for (Instant created : query.getResultList()) {
            days.computeIfPresent(created.atZone(LIMA).toLocalDate(), (d, n) -> n + 1);
        }
        return days.entrySet().stream().map(e -> new DashboardView.DayCount(e.getKey(), e.getValue())).toList();
    }

    /**
     * Hours from creation to the latest move to RESUELTO, for tickets that are solved now
     * (still RESUELTO or already confirmed and CERRADO by the client).
     */
    private List<Double> resolutionHours(AppUser actor) {
        var jpql = "select e.ticket.createdAt, max(e.occurredAt) from TicketEvent e join e.ticket t"
                + " where e.action = :action and e.detail like :resolved and t.status in :status";
        var query = scoped(actor, jpql, " group by e.ticket.id, e.ticket.createdAt", Object[].class);
        query.setParameter("action", TicketEvent.STATUS_CHANGED);
        query.setParameter("resolved", "%-> " + TicketStatus.RESUELTO.name());
        query.setParameter("status", TicketStatus.SOLVED);
        return query.getResultList().stream()
                .map(row -> Duration.between((Instant) row[0], (Instant) row[1]).toMinutes() / 60.0)
                .toList();
    }

    private long assignedToMe(AppUser actor) {
        return em.createQuery("select count(t) from Ticket t where t.assignee.id = :me and t.status not in :closed", Long.class)
                .setParameter("me", actor.getId())
                .setParameter("closed", TicketStatus.CLOSED)
                .getSingleResult();
    }

    private long unassignedOpen() {
        return em.createQuery("select count(t) from Ticket t where t.assignee is null and t.status not in :closed", Long.class)
                .setParameter("closed", TicketStatus.CLOSED)
                .getSingleResult();
    }

    /** Open tickets per internal user (zero included), plus an unassigned row when there are any. */
    private List<DashboardView.NamedCount> workload() {
        var open = new HashMap<Long, Long>();
        em.createQuery("select t.assignee.id, count(t) from Ticket t"
                        + " where t.assignee is not null and t.status not in :closed group by t.assignee.id", Object[].class)
                .setParameter("closed", TicketStatus.CLOSED)
                .getResultList()
                .forEach(row -> open.put((Long) row[0], (Long) row[1]));

        var rows = new ArrayList<DashboardView.NamedCount>();
        for (AppUser agent : users.findByRoleAndActiveTrueOrderByName(Role.INTERNO)) {
            rows.add(new DashboardView.NamedCount(agent.getId(), agent.getName(), open.getOrDefault(agent.getId(), 0L)));
        }
        rows.sort(Comparator.comparingLong(DashboardView.NamedCount::count).reversed()
                .thenComparing(DashboardView.NamedCount::name));
        long unassigned = unassignedOpen();
        if (unassigned > 0) {
            rows.add(new DashboardView.NamedCount(null, "Sin asignar", unassigned));
        }
        return rows;
    }

    private List<DashboardView.NamedCount> openByCompany() {
        return em.createQuery("select t.company.id, t.company.name, count(t) from Ticket t"
                        + " where t.status not in :closed group by t.company.id, t.company.name"
                        + " order by count(t) desc, t.company.name", Object[].class)
                .setParameter("closed", TicketStatus.CLOSED)
                .getResultList()
                .stream()
                .map(row -> new DashboardView.NamedCount((Long) row[0], (String) row[1], (Long) row[2]))
                .toList();
    }

    /** Hours logged this calendar month (Lima) on the tickets the actor can see. */
    private long minutesThisMonth(AppUser actor) {
        var query = scoped(actor, "select coalesce(sum(e.minutes), 0) from TimeEntry e join e.ticket t"
                + " where e.workDate >= :from", "", Long.class);
        query.setParameter("from", LocalDate.now(LIMA).withDayOfMonth(1));
        return query.getSingleResult();
    }

    private List<DashboardView.Activity> recentActivity(AppUser actor) {
        var query = scoped(actor, "select e from TicketEvent e join fetch e.ticket t join fetch e.actor where 1 = 1",
                " order by e.occurredAt desc, e.id desc", TicketEvent.class);
        return query.setMaxResults(RECENT_LIMIT).getResultList().stream()
                .map(e -> new DashboardView.Activity(
                        e.getTicket().getId(),
                        e.getTicket().getCode(),
                        e.getTicket().getTitle(),
                        e.getAction(),
                        e.getDetail(),
                        e.getActor().getName(),
                        e.getOccurredAt()))
                .toList();
    }

    /**
     * Builds a query whose ticket alias is {@code t}; for clients the company filter is appended
     * before {@code tail} (group by / order by).
     */
    private <T> TypedQuery<T> scoped(AppUser actor, String jpql, String tail, Class<T> type) {
        boolean client = actor.getRole() == Role.CLIENTE;
        var query = em.createQuery(jpql + (client ? " and t.company.id = :companyId" : "") + tail, type);
        if (client) {
            query.setParameter("companyId", actor.getCompany().getId());
        }
        return query;
    }

    private static <E extends Enum<E>> List<DashboardView.Count> toCounts(Map<E, Long> counts) {
        return counts.entrySet().stream().map(e -> new DashboardView.Count(e.getKey().name(), e.getValue())).toList();
    }

    private static double round1(double value) {
        return Math.round(value * 10) / 10.0;
    }
}
