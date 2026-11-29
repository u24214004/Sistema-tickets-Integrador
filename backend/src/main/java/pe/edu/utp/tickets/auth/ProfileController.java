package pe.edu.utp.tickets.auth;

import jakarta.validation.Valid;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import pe.edu.utp.tickets.api.ApiException;

/** What any signed-in user can do with their own account. */
@RestController
@RequestMapping("/api/profile")
public class ProfileController {

    private static final Logger log = LoggerFactory.getLogger(ProfileController.class);

    private final CurrentUser current;
    private final PasswordEncoder passwords;

    public ProfileController(CurrentUser current, PasswordEncoder passwords) {
        this.current = current;
        this.passwords = passwords;
    }

    @PutMapping("/password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void changePassword(@AuthenticationPrincipal Jwt jwt,
                               @Valid @RequestBody UserDtos.ChangeOwnPasswordRequest request) {
        AppUser user = current.resolve(jwt);
        if (!passwords.matches(request.currentPassword(), user.getPasswordHash())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Tu contraseña actual no es correcta");
        }
        if (request.currentPassword().equals(request.newPassword())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "La nueva contraseña debe ser distinta de la actual");
        }
        PasswordPolicy.check(request.newPassword());
        user.changePasswordHash(passwords.encode(request.newPassword()));
        log.info("Contraseña cambiada por su titular usuario_id={}", user.getId());
    }
}
