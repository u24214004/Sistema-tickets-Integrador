package pe.edu.utp.tickets.bags;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Collection;
import java.util.List;
import java.util.Objects;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pe.edu.utp.tickets.api.ApiException;
import pe.edu.utp.tickets.auth.AppUser;
import pe.edu.utp.tickets.auth.Role;
import pe.edu.utp.tickets.company.Company;
import pe.edu.utp.tickets.company.CompanyRepository;
import pe.edu.utp.tickets.hours.TimeEntry;
import pe.edu.utp.tickets.hours.TimeEntryRepository;

/**
 * Hour bags: what each company bought, how much is used and what is left. The team manages them;
 * a client only sees the bags of its own company. Crossing 80 % and 100 % sends one e-mail each.
 */
@Service
@Transactional(readOnly = true)
public class HourBagService {

    static final ZoneId LIMA = ZoneId.of("America/Lima");
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final Logger log = LoggerFactory.getLogger(HourBagService.class);

    private final HourBagRepository bags;
    private final CompanyRepository companies;
    private final TimeEntryRepository entries;
    private final ApplicationEventPublisher events;

    public HourBagService(HourBagRepository bags, CompanyRepository companies, TimeEntryRepository entries,
                          ApplicationEventPublisher events) {
        this.bags = bags;
        this.companies = companies;
        this.entries = entries;
        this.events = events;
    }

    public List<BagDtos.BagView> list(AppUser actor, Long companyId) {
        Long scope = actor.getRole() == Role.CLIENTE ? actor.getCompany().getId() : companyId;
        var list = scope == null ? bags.findAllByOrderByStartsOnDescIdDesc()
                : bags.findByCompanyIdOrderByStartsOnDescIdDesc(scope);
        return list.stream().map(this::view).toList();
    }

    @Transactional
    public BagDtos.BagView create(AppUser actor, BagDtos.BagRequest request) {
        requireInternal(actor);
        Company company = companies.findById(request.companyId())
                .orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST, "Empresa no disponible"));
        validate(company.getId(), request, -1L);
        var bag = bags.save(new HourBag(company, actor, request.name(), request.minutes(), request.startsOn(),
                request.endsOn(), request.notes()));
        log.info("Bolsa creada id={} empresa_id={} minutos={} actor_id={}", bag.getId(), company.getId(),
                bag.getMinutes(), actor.getId());
        checkThresholds(bag);
        return view(bag);
    }

    @Transactional
    public BagDtos.BagView update(AppUser actor, long id, BagDtos.BagRequest request) {
        requireInternal(actor);
        HourBag bag = bags.findById(id).orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Bolsa no encontrada"));
        if (!Objects.equals(bag.getCompany().getId(), request.companyId())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Una bolsa no puede cambiar de empresa");
        }
        validate(bag.getCompany().getId(), request, id);
        bag.update(request.name(), request.minutes(), request.startsOn(), request.endsOn(), request.notes());
        log.info("Bolsa actualizada id={} minutos={} actor_id={}", id, bag.getMinutes(), actor.getId());
        checkThresholds(bag);
        return view(bag);
    }

    /** After hours change on those days, re-evaluate the alerts of the bags that cover them. */
    @Transactional
    public void hoursChanged(Long companyId, Collection<LocalDate> days) {
        days.stream()
                .map(day -> bags.covering(companyId, day))
                .flatMap(java.util.Optional::stream)
                .distinct()
                .forEach(this::checkThresholds);
    }

    public BagAllocation.Result allocation(HourBag bag) {
        return BagAllocation.allocate(bag.getMinutes(), billable(bag));
    }

    List<TimeEntry> billable(HourBag bag) {
        return entries.forCompany(bag.getCompany().getId(), bag.getStartsOn(), bag.getEndsOn()).stream()
                .filter(TimeEntry::isBillable)
                .toList();
    }

    BagDtos.BagView view(HourBag bag) {
        var result = allocation(bag);
        int percent = (int) Math.round(result.usage(bag.getMinutes()) * 100);
        return new BagDtos.BagView(bag.getId(), bag.getCompany().getId(), bag.getCompany().getName(), bag.getName(),
                bag.getMinutes(), result.consumedMinutes(), result.remainingMinutes(), result.overflowMinutes(),
                percent, bag.getStartsOn(), bag.getEndsOn(), status(bag), bag.getNotes());
    }

    static BagDtos.Status status(HourBag bag) {
        LocalDate today = LocalDate.now(LIMA);
        if (today.isBefore(bag.getStartsOn())) {
            return BagDtos.Status.PROGRAMADA;
        }
        return today.isAfter(bag.getEndsOn()) ? BagDtos.Status.VENCIDA : BagDtos.Status.VIGENTE;
    }

    /**
     * One e-mail per threshold: the sent-at mark prevents repeats, and it is cleared when usage drops
     * below the threshold again (hours corrected, bag enlarged) so a later crossing warns again.
     */
    private void checkThresholds(HourBag bag) {
        double usage = allocation(bag).usage(bag.getMinutes());
        Instant now = Instant.now();
        if (usage < 1) {
            bag.setAlert100SentAt(null);
        }
        if (usage < 0.8) {
            bag.setAlert80SentAt(null);
        }
        if (usage >= 1 && bag.getAlert100SentAt() == null) {
            bag.setAlert100SentAt(now);
            // Jumping straight past 100 % makes the 80 % warning pointless.
            if (bag.getAlert80SentAt() == null) {
                bag.setAlert80SentAt(now);
            }
            events.publishEvent(new BagAlert(bag.getId(), 100));
            log.info("Bolsa id={} llegó al 100 %", bag.getId());
        } else if (usage >= 0.8 && bag.getAlert80SentAt() == null) {
            bag.setAlert80SentAt(now);
            events.publishEvent(new BagAlert(bag.getId(), 80));
            log.info("Bolsa id={} llegó al 80 %", bag.getId());
        }
    }

    private void validate(Long companyId, BagDtos.BagRequest request, Long editingId) {
        if (request.minutes() % 15 != 0) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Las horas de la bolsa van en tramos de 15 minutos");
        }
        if (request.endsOn().isBefore(request.startsOn())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "La vigencia debe terminar el mismo día o después de empezar");
        }
        var clash = bags.overlapping(companyId, request.startsOn(), request.endsOn(), editingId);
        if (!clash.isEmpty()) {
            HourBag other = clash.get(0);
            throw new ApiException(HttpStatus.CONFLICT, "Se cruza con la bolsa «" + other.getName() + "» ("
                    + DAY.format(other.getStartsOn()) + " al " + DAY.format(other.getEndsOn())
                    + "). Una empresa no puede tener dos bolsas vigentes el mismo día");
        }
    }

    private static void requireInternal(AppUser actor) {
        if (actor.getRole() != Role.INTERNO) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Solo el equipo interno administra las bolsas de horas");
        }
    }
}
