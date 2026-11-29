package pe.edu.utp.tickets.auth;

import org.springframework.http.HttpStatus;
import pe.edu.utp.tickets.api.ApiException;

/** 8 to 72 characters (BCrypt ignores anything longer) with at least one letter and one digit. */
public final class PasswordPolicy {

    public static final String RULE = "La contraseña debe tener entre 8 y 72 caracteres, con al menos una letra y un número";

    private PasswordPolicy() {
    }

    public static void check(String password) {
        boolean valid = password != null
                && password.length() >= 8
                && password.length() <= 72
                && password.chars().anyMatch(Character::isLetter)
                && password.chars().anyMatch(Character::isDigit);
        if (!valid) {
            throw new ApiException(HttpStatus.BAD_REQUEST, RULE);
        }
    }
}
