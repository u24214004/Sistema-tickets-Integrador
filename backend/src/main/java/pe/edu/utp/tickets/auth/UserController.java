package pe.edu.utp.tickets.auth;

import java.util.List;

import jakarta.validation.Valid;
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

/** Account administration; internal users only (URL rule in SecurityConfig, re-checked per request). */
@RestController
@RequestMapping("/api/users")
public class UserController {

    private final UserRepository users;
    private final UserAdminService admin;
    private final CurrentUser current;

    public UserController(UserRepository users, UserAdminService admin, CurrentUser current) {
        this.users = users;
        this.admin = admin;
        this.current = current;
    }

    public record AgentView(Long id, String name) {}

    /** Active internal users who can be responsible for a ticket. */
    @GetMapping("/agents")
    @Transactional(readOnly = true)
    public List<AgentView> agents(@AuthenticationPrincipal Jwt jwt) {
        current.requireInternal(jwt);
        return users.findByRoleAndActiveTrueOrderByName(Role.INTERNO)
                .stream()
                .map(u -> new AgentView(u.getId(), u.getName()))
                .toList();
    }

    @GetMapping
    public List<UserDtos.AdminView> list(@AuthenticationPrincipal Jwt jwt) {
        current.requireInternal(jwt);
        return admin.list();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public UserDtos.AdminView create(@AuthenticationPrincipal Jwt jwt,
                                     @Valid @RequestBody UserDtos.CreateRequest request) {
        return admin.create(current.requireInternal(jwt), request);
    }

    @PutMapping("/{id}")
    public UserDtos.AdminView update(@AuthenticationPrincipal Jwt jwt, @PathVariable long id,
                                     @Valid @RequestBody UserDtos.UpdateRequest request) {
        return admin.update(current.requireInternal(jwt), id, request);
    }

    @PutMapping("/{id}/status")
    public UserDtos.AdminView setStatus(@AuthenticationPrincipal Jwt jwt, @PathVariable long id,
                                        @Valid @RequestBody UserDtos.StatusRequest request) {
        return admin.setActive(current.requireInternal(jwt), id, request.active());
    }

    @PutMapping("/{id}/password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void resetPassword(@AuthenticationPrincipal Jwt jwt, @PathVariable long id,
                              @Valid @RequestBody UserDtos.PasswordRequest request) {
        admin.resetPassword(current.requireInternal(jwt), id, request.password());
    }
}
