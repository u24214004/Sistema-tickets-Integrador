package pe.edu.utp.tickets.bags;

import java.time.LocalDate;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public final class BagDtos {

    private BagDtos() {
    }

    public enum Status {
        /** Today falls inside the period. */
        VIGENTE,
        /** Starts in the future. */
        PROGRAMADA,
        /** Already ended. */
        VENCIDA
    }

    public record BagRequest(
            @NotNull(message = "Selecciona la empresa") @Positive
            Long companyId,

            @NotBlank(message = "Ponle un nombre a la bolsa") @Size(max = 100)
            String name,

            @NotNull(message = "Indica las horas compradas")
            @Min(value = 60, message = "La bolsa debe tener al menos 1 hora")
            @Max(value = 600_000, message = "La bolsa admite hasta 10 000 horas")
            Integer minutes,

            @NotNull(message = "Indica el inicio de la vigencia")
            LocalDate startsOn,

            @NotNull(message = "Indica el fin de la vigencia")
            LocalDate endsOn,

            @Size(max = 500)
            String notes
    ) {}

    /**
     * @param consumedMinutes billable hours of the company inside the period (may exceed purchased)
     * @param overflowMinutes hours beyond what was purchased, billed separately
     */
    public record BagView(
            Long id,
            Long companyId,
            String companyName,
            String name,
            int purchasedMinutes,
            long consumedMinutes,
            long remainingMinutes,
            long overflowMinutes,
            int usagePercent,
            LocalDate startsOn,
            LocalDate endsOn,
            Status status,
            String notes
    ) {}
}
