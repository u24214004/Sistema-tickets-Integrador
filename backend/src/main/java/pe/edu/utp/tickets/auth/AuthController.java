package pe.edu.utp.tickets.auth;

import java.time.Duration;
import java.time.Instant;
import java.util.Locale;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import pe.edu.utp.tickets.api.ApiException;
import pe.edu.utp.tickets.api.TooManyAttemptsException;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private static final Logger log = LoggerFactory.getLogger(AuthController.class);

    private final UserRepository users;
    private final PasswordEncoder passwords;
    private final JwtEncoder encoder;
    private final CurrentUser current;
    private final LoginAttemptService attempts;
    private final String dummyHash;
    private final Counter loginSucceeded;
    private final Counter loginFailed;
    private final Counter loginBlocked;

    public AuthController(
            UserRepository users,
            PasswordEncoder passwords,
            JwtEncoder encoder,
            CurrentUser current,
            LoginAttemptService attempts,
            MeterRegistry metrics
    ) {
        this.users = users;
        this.passwords = passwords;
        this.encoder = encoder;
        this.current = current;
        this.attempts = attempts;
        this.dummyHash = passwords.encode("nonexistent-account");
        // Exported as tickets_login_attempts_total{outcome=...}; never tagged with emails or addresses.
        this.loginSucceeded = loginCounter(metrics, "success");
        this.loginFailed = loginCounter(metrics, "failure");
        this.loginBlocked = loginCounter(metrics, "blocked");
    }

    private static Counter loginCounter(MeterRegistry metrics, String outcome) {
        return Counter.builder("tickets.login.attempts")
                .description("Login attempts by outcome")
                .tag("outcome", outcome)
                .register(metrics);
    }

    public record LoginRequest(
            @NotBlank @Email @Size(max = 150) String email,
            @NotBlank @Size(max = 72) String password
    ) {}

    public record UserView(
            Long id,
            String name,
            String email,
            Role role,
            Long companyId,
            String companyName
    ) {
        public static UserView of(AppUser user) {
            return new UserView(
                    user.getId(),
                    user.getName(),
                    user.getEmail(),
                    user.getRole(),
                    user.getCompany() == null ? null : user.getCompany().getId(),
                    user.getCompany() == null ? null : user.getCompany().getName()
            );
        }
    }

    public record LoginResponse(String token, Instant expiresAt, UserView user) {}

    @PostMapping("/login")
    @Transactional(readOnly = true)
    public LoginResponse login(@Valid @RequestBody LoginRequest request, HttpServletRequest http) {
        String email = request.email().trim().toLowerCase(Locale.ROOT);
        // The socket address is used on purpose: X-Forwarded-For is client-controlled
        // unless a trusted proxy is configured, so trusting it would allow bypassing the limit.
        String address = http.getRemoteAddr();

        Duration wait = attempts.retryAfter(email, address);
        if (!wait.isZero()) {
            log.warn("Inicio de sesión bloqueado temporalmente origen={} espera_s={}", address, wait.toSeconds());
            loginBlocked.increment();
            throw new TooManyAttemptsException(wait);
        }

        AppUser user = users.findByEmail(email).orElse(null);
        boolean valid = passwords.matches(request.password(), user == null ? dummyHash : user.getPasswordHash());

        if (user == null || !valid) {
            attempts.recordFailure(email, address);
            loginFailed.increment();
            throw new ApiException(HttpStatus.UNAUTHORIZED, "Credenciales incorrectas");
        }
        if (!user.isActive()) {
            // Only revealed after the right password, so it does not help guessing accounts.
            throw new ApiException(HttpStatus.FORBIDDEN, "Tu cuenta está desactivada. Contacta al equipo de TechConsulting");
        }
        attempts.recordSuccess(email);
        loginSucceeded.increment();

        Instant now = Instant.now();
        Instant expiresAt = now.plusSeconds(3600);

        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer("techconsulting-tickets")
                .subject(user.getId().toString())
                .issuedAt(now)
                .expiresAt(expiresAt)
                .claim("role", user.getRole().name())
                .build();

        var token = encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims));
        return new LoginResponse(token.getTokenValue(), claims.getExpiresAt(), UserView.of(user));
    }

    @GetMapping("/me")
    @Transactional(readOnly = true)
    public UserView me(@AuthenticationPrincipal Jwt jwt) {
        return UserView.of(current.resolve(jwt));
    }
}
