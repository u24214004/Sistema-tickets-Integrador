package pe.edu.utp.tickets.auth;

import java.util.List;

import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/users")
public class UserController {

    private final UserRepository users;

    public UserController(UserRepository users) {
        this.users = users;
    }

    public record AgentView(Long id, String name) {}

    /** Internal users who can be responsible for a ticket. */
    @GetMapping("/agents")
    @Transactional(readOnly = true)
    public List<AgentView> agents() {
        return users.findByRoleOrderByName(Role.INTERNO)
                .stream()
                .map(u -> new AgentView(u.getId(), u.getName()))
                .toList();
    }
}
