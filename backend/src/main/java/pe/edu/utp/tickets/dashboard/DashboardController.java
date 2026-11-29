package pe.edu.utp.tickets.dashboard;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import pe.edu.utp.tickets.auth.CurrentUser;

@RestController
@RequestMapping("/api/dashboard")
public class DashboardController {

    private final DashboardService dashboard;
    private final CurrentUser current;

    public DashboardController(DashboardService dashboard, CurrentUser current) {
        this.dashboard = dashboard;
        this.current = current;
    }

    @GetMapping
    @Transactional(readOnly = true)
    public DashboardView overview(@AuthenticationPrincipal Jwt jwt) {
        return dashboard.overview(current.resolve(jwt));
    }
}
