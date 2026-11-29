package pe.edu.utp.tickets.auth;

import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import pe.edu.utp.tickets.api.ApiException;

@Service
public class CurrentUser {

    private final UserRepository users;

    public CurrentUser(UserRepository users) {
        this.users = users;
    }

    public AppUser resolve(Jwt jwt) {
        AppUser user;
        try {
            user = users.findById(Long.parseLong(jwt.getSubject()))
                    .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "Sesión inválida"));
        } catch (NumberFormatException e) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "Sesión inválida");
        }
        if (!user.isActive()) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "Tu cuenta está desactivada");
        }
        // The role travels in the token; if an administrator changed it, the old token must not keep it.
        if (!user.getRole().name().equals(jwt.getClaimAsString("role"))) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "Tus permisos cambiaron. Inicia sesión nuevamente");
        }
        return user;
    }

    /** For administration endpoints: the URL rule already requires the role, this checks it is still current. */
    public AppUser requireInternal(Jwt jwt) {
        AppUser user = resolve(jwt);
        if (user.getRole() != Role.INTERNO) {
            throw new ApiException(HttpStatus.FORBIDDEN, "No tienes permiso para realizar esta operación");
        }
        return user;
    }
}
