package pe.edu.utp.tickets.hours;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Objects;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pe.edu.utp.tickets.api.ApiException;
import pe.edu.utp.tickets.auth.AppUser;
import pe.edu.utp.tickets.auth.Role;
import pe.edu.utp.tickets.auth.UserRepository;
import pe.edu.utp.tickets.bags.HourBagService;
import pe.edu.utp.tickets.ticket.EventRepository;
import pe.edu.utp.tickets.ticket.Ticket;
import pe.edu.utp.tickets.ticket.TicketEvent;
import pe.edu.utp.tickets.ticket.TicketService;

/**
 * Hours worked on tickets. Rules:
 * <ul>
 *   <li>Only the internal team logs hours; clients can read those of their company's tickets.</li>
 *   <li>Quarter-hour steps, at most 12 hours per consultant and day, never in the future.</li>
 *   <li>Only the current month (America/Lima) is open: closed months keep the monthly settlement stable.</li>
 *   <li>Each consultant changes only the entries they did or typed in.</li>
 * </ul>
 */
@Service
@Transactional(readOnly = true)
public class TimeEntryService {

    static final ZoneId LIMA = ZoneId.of("America/Lima");
    static final int DAILY_LIMIT_MINUTES = 12 * 60;

    private static final Logger log = LoggerFactory.getLogger(TimeEntryService.class);

    private final TimeEntryRepository entries;
    private final TicketService tickets;
    private final UserRepository users;
    private final EventRepository events;
    private final HourBagService bags;

    public TimeEntryService(TimeEntryRepository entries, TicketService tickets, UserRepository users,
                            EventRepository events, HourBagService bags) {
        this.entries = entries;
        this.tickets = tickets;
        this.users = users;
        this.events = events;
        this.bags = bags;
    }

    public TimeEntryDtos.TicketHours forTicket(AppUser actor, long ticketId) {
        Ticket ticket = tickets.requireVisible(actor, ticketId);
        var list = entries.findByTicketIdOrderByWorkDateDescIdDesc(ticket.getId()).stream()
                .map(e -> view(actor, e))
                .toList();
        long total = list.stream().mapToLong(TimeEntryDtos.EntryView::minutes).sum();
        long billable = list.stream().filter(TimeEntryDtos.EntryView::billable)
                .mapToLong(TimeEntryDtos.EntryView::minutes).sum();
        return new TimeEntryDtos.TicketHours(list, total, billable);
    }

    @Transactional
    public TimeEntryDtos.EntryView log(AppUser actor, long ticketId, TimeEntryDtos.EntryRequest request) {
        requireInternal(actor);
        Ticket ticket = tickets.requireVisible(actor, ticketId);
        AppUser consultant = consultantFor(actor, request.consultantId());
        validate(consultant, request, null);

        var entry = entries.save(new TimeEntry(ticket, consultant, actor, request.workDate(), request.minutes(),
                request.description(), request.billable()));
        record(ticket, actor, TicketEvent.HOURS_LOGGED, entry);
        bags.hoursChanged(ticket.getCompany().getId(), List.of(entry.getWorkDate()));
        log.info("Horas registradas ticket_id={} consultor_id={} minutos={} actor_id={}",
                ticket.getId(), consultant.getId(), entry.getMinutes(), actor.getId());
        return view(actor, entry);
    }

    @Transactional
    public TimeEntryDtos.EntryView update(AppUser actor, long entryId, TimeEntryDtos.EntryRequest request) {
        TimeEntry entry = editable(actor, entryId);
        validate(entry.getConsultant(), request, entry.getId());
        LocalDate previousDay = entry.getWorkDate();
        entry.update(request.workDate(), request.minutes(), request.description(), request.billable());
        record(entry.getTicket(), actor, TicketEvent.HOURS_CORRECTED, entry);
        // The day may have moved to another bag: both are re-evaluated.
        bags.hoursChanged(entry.getTicket().getCompany().getId(), List.of(previousDay, entry.getWorkDate()));
        log.info("Horas corregidas id={} minutos={} actor_id={}", entryId, entry.getMinutes(), actor.getId());
        return view(actor, entry);
    }

    @Transactional
    public void delete(AppUser actor, long entryId) {
        TimeEntry entry = editable(actor, entryId);
        record(entry.getTicket(), actor, TicketEvent.HOURS_DELETED, entry);
        entries.delete(entry);
        bags.hoursChanged(entry.getTicket().getCompany().getId(), List.of(entry.getWorkDate()));
        log.info("Horas eliminadas id={} actor_id={}", entryId, actor.getId());
    }

    /** The signed-in consultant's entries in a date range (a week in the UI; at most 31 days). */
    public List<TimeEntryDtos.EntryView> mine(AppUser actor, LocalDate from, LocalDate to) {
        requireInternal(actor);
        if (from.isAfter(to) || ChronoUnit.DAYS.between(from, to) > 31) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Elige un rango de hasta 31 días");
        }
        return entries.findByConsultantIdAndWorkDateBetweenOrderByWorkDateAscIdAsc(actor.getId(), from, to)
                .stream()
                .map(e -> view(actor, e))
                .toList();
    }

    /** Hours shown as "1.5 h"; used in the ticket history. */
    static String hours(int minutes) {
        return new BigDecimal(minutes).divide(BigDecimal.valueOf(60), 2, java.math.RoundingMode.HALF_UP)
                .stripTrailingZeros().toPlainString() + " h";
    }

    static LocalDate today() {
        return LocalDate.now(LIMA);
    }

    static boolean isOpen(LocalDate day) {
        return !day.isBefore(today().withDayOfMonth(1));
    }

    private void validate(AppUser consultant, TimeEntryDtos.EntryRequest request, Long editingId) {
        if (request.minutes() % 15 != 0) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Registra las horas en tramos de 15 minutos");
        }
        if (request.workDate().isAfter(today())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "No se pueden registrar horas en fechas futuras");
        }
        if (!isOpen(request.workDate())) {
            throw new ApiException(HttpStatus.CONFLICT, "Ese mes ya está cerrado: solo se registran horas del mes en curso");
        }
        long already = entries.minutesOnDay(consultant.getId(), request.workDate(), editingId == null ? -1L : editingId);
        if (already + request.minutes() > DAILY_LIMIT_MINUTES) {
            throw new ApiException(HttpStatus.BAD_REQUEST, consultant.getName() + " ya tiene " + hours((int) already)
                    + " ese día; el máximo diario es 12 h");
        }
    }

    private TimeEntry editable(AppUser actor, long entryId) {
        requireInternal(actor);
        TimeEntry entry = entries.findById(entryId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Registro de horas no encontrado"));
        if (!isOwn(actor, entry)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Solo puedes modificar tus propios registros de horas");
        }
        if (!isOpen(entry.getWorkDate())) {
            throw new ApiException(HttpStatus.CONFLICT, "Ese mes ya está cerrado: el registro no se puede modificar");
        }
        return entry;
    }

    private AppUser consultantFor(AppUser actor, Long consultantId) {
        if (consultantId == null || Objects.equals(consultantId, actor.getId())) {
            return actor;
        }
        return users.findById(consultantId)
                .filter(u -> u.getRole() == Role.INTERNO && u.isActive())
                .orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST,
                        "Las horas se registran a nombre de un usuario activo del equipo interno"));
    }

    private void record(Ticket ticket, AppUser actor, String action, TimeEntry entry) {
        String detail = hours(entry.getMinutes());
        if (!Objects.equals(entry.getConsultant().getId(), actor.getId())) {
            detail += " · " + entry.getConsultant().getName();
        }
        events.save(TicketEvent.hours(ticket, actor, action, detail));
    }

    private static boolean isOwn(AppUser actor, TimeEntry entry) {
        return Objects.equals(entry.getConsultant().getId(), actor.getId())
                || Objects.equals(entry.getCreatedBy().getId(), actor.getId());
    }

    private static void requireInternal(AppUser actor) {
        if (actor.getRole() != Role.INTERNO) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Solo el equipo interno registra horas");
        }
    }

    private static TimeEntryDtos.EntryView view(AppUser actor, TimeEntry e) {
        boolean editable = actor.getRole() == Role.INTERNO && isOwn(actor, e) && isOpen(e.getWorkDate());
        return new TimeEntryDtos.EntryView(e.getId(), e.getTicket().getId(), e.getTicket().getCode(),
                e.getTicket().getTitle(), e.getConsultant().getId(), e.getConsultant().getName(), e.getWorkDate(),
                e.getMinutes(), e.getDescription(), e.isBillable(), editable);
    }
}
