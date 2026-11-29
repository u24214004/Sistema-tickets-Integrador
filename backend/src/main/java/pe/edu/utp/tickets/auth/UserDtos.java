package pe.edu.utp.tickets.auth;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public final class UserDtos {

    private UserDtos() {
    }

    public record CreateRequest(
            @NotBlank(message = "Ingresa el nombre") @Size(max = 100, message = "El nombre admite hasta 100 caracteres")
            String name,

            @NotBlank(message = "Ingresa el correo") @Email(message = "Ingresa un correo válido") @Size(max = 150)
            String email,

            @NotNull(message = "Selecciona un rol")
            Role role,

            @Positive
            Long companyId,

            @NotBlank(message = "Ingresa una contraseña inicial")
            String password
    ) {}

    public record UpdateRequest(
            @NotBlank(message = "Ingresa el nombre") @Size(max = 100, message = "El nombre admite hasta 100 caracteres")
            String name,

            @NotBlank(message = "Ingresa el correo") @Email(message = "Ingresa un correo válido") @Size(max = 150)
            String email,

            @NotNull(message = "Selecciona un rol")
            Role role,

            @Positive
            Long companyId
    ) {}

    public record StatusRequest(@NotNull Boolean active) {}

    public record PasswordRequest(@NotBlank(message = "Ingresa la nueva contraseña") String password) {}

    public record ChangeOwnPasswordRequest(
            @NotBlank(message = "Ingresa tu contraseña actual") String currentPassword,
            @NotBlank(message = "Ingresa la nueva contraseña") String newPassword
    ) {}

    /** @param activeAssigned tickets not yet resolved where this user is the responsible */
    public record AdminView(
            Long id,
            String name,
            String email,
            Role role,
            Long companyId,
            String companyName,
            boolean active,
            long activeAssigned
    ) {
        public static AdminView of(AppUser u, long activeAssigned) {
            return new AdminView(u.getId(), u.getName(), u.getEmail(), u.getRole(),
                    u.getCompany() == null ? null : u.getCompany().getId(),
                    u.getCompany() == null ? null : u.getCompany().getName(),
                    u.isActive(), activeAssigned);
        }
    }
}
