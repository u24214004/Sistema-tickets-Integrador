package pe.edu.utp.tickets.bags;

import java.time.YearMonth;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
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
 * Monthly settlement of a company: every hour worked in the month, what was charged to the bag and
 * what is overflow to bill separately. A bag that spans several months is filled in date order
 * over its whole period, so earlier months are charged first.
 */
@Service
@Transactional(readOnly = true)
public class SettlementService {

    static final String NO_BAG = "Sin bolsa";
    private static final Logger log = LoggerFactory.getLogger(SettlementService.class);

    private final CompanyRepository companies;
    private final TimeEntryRepository entries;
    private final HourBagRepository bags;
    private final HourBagService bagService;

    public SettlementService(CompanyRepository companies, TimeEntryRepository entries, HourBagRepository bags,
                             HourBagService bagService) {
        this.companies = companies;
        this.entries = entries;
        this.bags = bags;
        this.bagService = bagService;
    }

    /** Clients always get their own company; the team must say which one. */
    public SettlementDtos.Settlement settle(AppUser actor, Long companyId, YearMonth month) {
        Long scope = actor.getRole() == Role.CLIENTE ? actor.getCompany().getId() : companyId;
        if (scope == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Selecciona la empresa");
        }
        Company company = companies.findById(scope)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Empresa no encontrada"));
        var from = month.atDay(1);
        var to = month.atEndOfMonth();

        var monthBags = bags.overlapping(company.getId(), from, to, -1L);
        Map<Long, String> bagOf = new HashMap<>();
        Map<Long, BagAllocation.Split> splits = new HashMap<>();
        for (HourBag bag : monthBags) {
            var allocation = bagService.allocation(bag);
            allocation.byEntry().forEach((entryId, split) -> {
                splits.put(entryId, split);
                bagOf.put(entryId, bag.getName());
            });
        }

        List<SettlementDtos.Row> rows = entries.forCompany(company.getId(), from, to).stream()
                .map(e -> row(e, bagOf, splits))
                .toList();
        long total = rows.stream().mapToLong(SettlementDtos.Row::minutes).sum();
        long billable = rows.stream().filter(SettlementDtos.Row::billable).mapToLong(SettlementDtos.Row::minutes).sum();
        long inBag = rows.stream().mapToLong(SettlementDtos.Row::bagMinutes).sum();
        long overflow = rows.stream().mapToLong(SettlementDtos.Row::overflowMinutes).sum();

        log.debug("Liquidación empresa_id={} mes={} registros={}", company.getId(), month, rows.size());
        return new SettlementDtos.Settlement(company.getId(), company.getName(), company.getRuc(), month.toString(),
                from, to, new SettlementDtos.Totals(total, billable, total - billable, inBag, overflow),
                monthBags.stream().map(bagService::view).toList(), rows);
    }

    private static SettlementDtos.Row row(TimeEntry e, Map<Long, String> bagOf,
                                          Map<Long, BagAllocation.Split> splits) {
        String bagName = null;
        int inBag = 0;
        int overflow = 0;
        if (e.isBillable()) {
            var split = splits.get(e.getId());
            if (split == null) {
                bagName = NO_BAG;
                overflow = e.getMinutes();
            } else {
                bagName = bagOf.get(e.getId());
                inBag = split.bagMinutes();
                overflow = split.overflowMinutes();
            }
        }
        return new SettlementDtos.Row(e.getId(), e.getWorkDate(), e.getTicket().getCode(), e.getTicket().getTitle(),
                e.getConsultant().getName(), e.getDescription(), e.getMinutes(), e.isBillable(), bagName, inBag,
                overflow);
    }
}
