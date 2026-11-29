package pe.edu.utp.tickets.hours;

import java.time.LocalDate;
import java.util.List;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public final class TimeEntryDtos {

    private TimeEntryDtos() {
    }

    /** @param consultantId who did the work; defaults to the signed-in user */
    public record EntryRequest(
            @NotNull(message = "Indica la fecha del trabajo")
            LocalDate workDate,

            @NotNull(message = "Indica las horas")
            @Min(value = 15, message = "El mínimo es 15 minutos")
            @Max(value = 720, message = "Un registro admite hasta 12 horas")
            Integer minutes,

            @NotBlank(message = "Describe el trabajo realizado")
            @Size(max = 500, message = "La descripción admite hasta 500 caracteres")
            String description,

            boolean billable,

            @Positive
            Long consultantId
    ) {}

    /** @param editable whether the requesting user may still change or delete it */
    public record EntryView(
            Long id,
            long ticketId,
            String ticketCode,
            String ticketTitle,
            Long consultantId,
            String consultantName,
            LocalDate workDate,
            int minutes,
            String description,
            boolean billable,
            boolean editable
    ) {}

    public record TicketHours(List<EntryView> entries, long totalMinutes, long billableMinutes) {}
}
