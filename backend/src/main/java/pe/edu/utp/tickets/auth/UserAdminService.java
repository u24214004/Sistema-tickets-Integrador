package pe.edu.utp.tickets.auth;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import jakarta.persistence.EntityManager;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pe.edu.utp.tickets.api.ApiException;
import pe.edu.utp.tickets.company.Company;
import pe.edu.utp.tickets.company.CompanyRepository;
import pe.edu.utp.tickets.ticket.TicketStatus;

/**
 * Account administration for the internal team. Guards against locking the team out: nobody can
 * deactivate themselves or change their own role, and an internal user with active tickets must
 * hand them over before being deactivated or turned into a client.
 */
@Service
@Transactional(readOnly = true)
public class UserAdminService {

    private static final Logger log = LoggerFactory.getLogger(UserAdminService.class);

    private final UserRepository users;
    private final CompanyRepository companies;
    private final PasswordEncoder passwords;
    private final EntityManager em;

    public UserAdminService(UserRepository users, CompanyRepository companies, PasswordEncoder passwords,
                            EntityManager em) {
        this.users = users;
        this.companies = companies;
        this.passwords = passwords;
        this.em = em;
    }

    public List<UserDtos.AdminView> list() {
        Map<Long, Long> assigned = activeAssignedByUser();
        return users.findAll().stream()
                .sorted(Comparator.comparing(AppUser::isActive).reversed()
                        .thenComparing(AppUser::getRole)
                        .thenComparing(u -> u.getName().toLowerCase(Locale.ROOT)))
                .map(u -> UserDtos.AdminView.of(u, assigned.getOrDefault(u.getId(), 0L)))
                .toList();
    }

    @Transactional
    public UserDtos.AdminView create(AppUser actor, UserDtos.CreateRequest request) {
        String email = normalizeEmail(request.email());
        if (users.existsByEmail(email)) {
            throw new ApiException(HttpStatus.CONFLICT, "Ya existe una cuenta con ese correo");
        }
        PasswordPolicy.check(request.password());
        Company company = companyFor(request.role(), request.companyId());
        var user = users.save(new AppUser(StringUtils.normalizeSpace(request.name()), email,
                passwords.encode(request.password()), request.role(), company));
        log.info("Usuario creado id={} rol={} actor_id={}", user.getId(), user.getRole(), actor.getId());
        return UserDtos.AdminView.of(user, 0);
    }

    @Transactional
    public UserDtos.AdminView update(AppUser actor, long id, UserDtos.UpdateRequest request) {
        AppUser user = find(id);
        String email = normalizeEmail(request.email());
        if (users.existsByEmailAndIdNot(email, id)) {
            throw new ApiException(HttpStatus.CONFLICT, "Ya existe una cuenta con ese correo");
        }
        if (user.getId().equals(actor.getId()) && request.role() != user.getRole()) {
            throw new ApiException(HttpStatus.CONFLICT, "No puedes cambiar tu propio rol");
        }
        long assigned = activeAssigned(user);
        if (user.getRole() == Role.INTERNO && request.role() == Role.CLIENTE && assigned > 0) {
            throw new ApiException(HttpStatus.CONFLICT, handOver(assigned));
        }
        Company company = companyFor(request.role(), request.companyId());
        user.update(StringUtils.normalizeSpace(request.name()), email, request.role(), company);
        log.info("Usuario actualizado id={} rol={} actor_id={}", id, user.getRole(), actor.getId());
        return UserDtos.AdminView.of(user, user.getRole() == Role.INTERNO ? assigned : 0);
    }

    @Transactional
    public UserDtos.AdminView setActive(AppUser actor, long id, boolean active) {
        AppUser user = find(id);
        if (!active && user.getId().equals(actor.getId())) {
            throw new ApiException(HttpStatus.CONFLICT, "No puedes desactivar tu propia cuenta");
        }
        long assigned = activeAssigned(user);
        if (!active && assigned > 0) {
            throw new ApiException(HttpStatus.CONFLICT, handOver(assigned));
        }
        user.setActive(active);
        log.info("Usuario {} id={} actor_id={}", active ? "activado" : "desactivado", id, actor.getId());
        return UserDtos.AdminView.of(user, assigned);
    }

    @Transactional
    public void resetPassword(AppUser actor, long id, String password) {
        AppUser user = find(id);
        PasswordPolicy.check(password);
        user.changePasswordHash(passwords.encode(password));
        log.info("Contraseña restablecida usuario_id={} actor_id={}", id, actor.getId());
    }

    private AppUser find(long id) {
        return users.findById(id).orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Usuario no encontrado"));
    }

    private Company companyFor(Role role, Long companyId) {
        if (role != Role.CLIENTE) {
            return null;
        }
        if (companyId == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Selecciona la empresa del cliente");
        }
        return companies.findById(companyId)
                .orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST, "Empresa no disponible"));
    }

    private long activeAssigned(AppUser user) {
        return em.createQuery("select count(t) from Ticket t where t.assignee.id = :id and t.status <> :resolved",
                        Long.class)
                .setParameter("id", user.getId())
                .setParameter("resolved", TicketStatus.RESUELTO)
                .getSingleResult();
    }

    private Map<Long, Long> activeAssignedByUser() {
        var counts = new HashMap<Long, Long>();
        em.createQuery("select t.assignee.id, count(t) from Ticket t where t.assignee is not null"
                        + " and t.status <> :resolved group by t.assignee.id", Object[].class)
                .setParameter("resolved", TicketStatus.RESUELTO)
                .getResultList()
                .forEach(row -> counts.put((Long) row[0], (Long) row[1]));
        return counts;
    }

    private static String handOver(long assigned) {
        return "Tiene " + assigned + (assigned == 1 ? " ticket activo asignado" : " tickets activos asignados")
                + ". Reasígnalos antes de continuar";
    }

    static String normalizeEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }
}
