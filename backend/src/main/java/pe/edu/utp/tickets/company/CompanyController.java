package pe.edu.utp.tickets.company;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import jakarta.persistence.EntityManager;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import pe.edu.utp.tickets.api.ApiException;
import pe.edu.utp.tickets.auth.CurrentUser;
import pe.edu.utp.tickets.ticket.TicketStatus;

/** Client companies. Internal users only (URL rule in SecurityConfig, re-checked per request). */
@RestController
@RequestMapping("/api/companies")
public class CompanyController {

    private static final Logger log = LoggerFactory.getLogger(CompanyController.class);

    private final CompanyRepository companies;
    private final EntityManager em;
    private final CurrentUser current;

    public CompanyController(CompanyRepository companies, EntityManager em, CurrentUser current) {
        this.companies = companies;
        this.em = em;
        this.current = current;
    }

    /** @param users client accounts of the company; activeTickets not yet resolved */
    public record CompanyView(Long id, String name, String ruc, long users, long activeTickets) {}

    /** RUC: 11 digits, starting with 10 (person) or 20 (company), as SUNAT issues them. */
    public record CompanyRequest(
            @NotBlank(message = "Ingresa el RUC")
            @Pattern(regexp = "\\s*(10|20)\\d{9}\\s*", message = "El RUC debe tener 11 dígitos y empezar con 10 o 20")
            String ruc,

            @NotBlank(message = "Ingresa la razón social")
            @Size(max = 150, message = "La razón social admite hasta 150 caracteres")
            String name
    ) {}

    @GetMapping
    @Transactional(readOnly = true)
    public List<CompanyView> list(@AuthenticationPrincipal Jwt jwt) {
        current.requireInternal(jwt);
        Map<Long, Long> users = countBy("select u.company.id, count(u) from AppUser u"
                + " where u.company is not null group by u.company.id", false);
        Map<Long, Long> active = countBy("select t.company.id, count(t) from Ticket t"
                + " where t.status <> :resolved group by t.company.id", true);
        return companies.findAll(Sort.by("name"))
                .stream()
                .map(c -> view(c, users, active))
                .toList();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public CompanyView create(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody CompanyRequest request) {
        var actor = current.requireInternal(jwt);
        String ruc = request.ruc().trim();
        if (companies.existsByRuc(ruc)) {
            throw new ApiException(HttpStatus.CONFLICT, "Ya existe una empresa con ese RUC");
        }
        var company = companies.save(new Company(ruc, StringUtils.normalizeSpace(request.name())));
        log.info("Empresa creada id={} actor_id={}", company.getId(), actor.getId());
        return new CompanyView(company.getId(), company.getName(), company.getRuc(), 0, 0);
    }

    @PutMapping("/{id}")
    @Transactional
    public CompanyView update(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable long id,
            @Valid @RequestBody CompanyRequest request
    ) {
        var actor = current.requireInternal(jwt);
        var company = companies.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Empresa no encontrada"));
        String ruc = request.ruc().trim();
        if (companies.existsByRucAndIdNot(ruc, id)) {
            throw new ApiException(HttpStatus.CONFLICT, "Ya existe una empresa con ese RUC");
        }
        company.update(ruc, StringUtils.normalizeSpace(request.name()));
        log.info("Empresa actualizada id={} actor_id={}", id, actor.getId());
        var users = countBy("select u.company.id, count(u) from AppUser u where u.company is not null"
                + " group by u.company.id", false);
        var active = countBy("select t.company.id, count(t) from Ticket t where t.status <> :resolved"
                + " group by t.company.id", true);
        return view(company, users, active);
    }

    private Map<Long, Long> countBy(String jpql, boolean resolvedParam) {
        var query = em.createQuery(jpql, Object[].class);
        if (resolvedParam) {
            query.setParameter("resolved", TicketStatus.RESUELTO);
        }
        var counts = new HashMap<Long, Long>();
        query.getResultList().forEach(row -> counts.put((Long) row[0], (Long) row[1]));
        return counts;
    }

    private static CompanyView view(Company c, Map<Long, Long> users, Map<Long, Long> active) {
        return new CompanyView(c.getId(), c.getName(), c.getRuc(),
                users.getOrDefault(c.getId(), 0L), active.getOrDefault(c.getId(), 0L));
    }
}
