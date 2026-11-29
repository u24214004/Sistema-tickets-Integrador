package pe.edu.utp.tickets.ticket;

import java.time.Instant;
import java.util.List;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import org.springframework.data.domain.Page;

public final class TicketDtos {

    private TicketDtos() {
    }

    public record CreateRequest(
            @NotBlank(message = "Ingresa un asunto")
            @Size(max = 150)
            String title,

            @NotBlank(message = "Ingresa una descripción")
            @Size(max = 4000)
            String description,

            @NotNull(message = "Selecciona una severidad")
            Severity severity,

            @Positive
            Long companyId
    ) {}

    public record UpdateRequest(
            @NotBlank(message = "Ingresa un asunto")
            @Size(max = 150)
            String title,

            @NotBlank(message = "Ingresa una descripción")
            @Size(max = 4000)
            String description,

            @NotNull(message = "Selecciona una severidad")
            Severity severity,

            @NotNull(message = "Selecciona un estado")
            TicketStatus status,

            @Positive
            Long companyId
    ) {}

    public record CommentRequest(
            @NotBlank(message = "Escribe un comentario")
            @Size(max = 4000, message = "El comentario admite hasta 4000 caracteres")
            String body,

            boolean internal
    ) {}

    public record CommentView(
            Long id,
            String body,
            boolean internal,
            Long authorId,
            String authorName,
            String authorRole,
            Instant createdAt
    ) {
        public static CommentView of(TicketComment c) {
            return new CommentView(c.getId(), c.getBody(), c.isInternal(), c.getAuthor().getId(),
                    c.getAuthor().getName(), c.getAuthor().getRole().name(), c.getCreatedAt());
        }
    }

    public record ReopenRequest(
            @NotBlank(message = "Cuéntanos qué sigue fallando")
            @Size(max = 4000, message = "El detalle admite hasta 4000 caracteres")
            String reason
    ) {}

    public record AssignRequest(
            @Positive
            Long assigneeId
    ) {}

    public record View(
            Long id,
            String code,
            String title,
            String description,
            Long companyId,
            String companyName,
            String requesterName,
            Severity severity,
            TicketStatus status,
            Instant createdAt,
            Long assigneeId,
            String assigneeName,
            int loggedMinutes,
            String cancelledByName,
            Instant cancelledAt,
            String closedByName,
            Instant closedAt
    ) {
        public static View of(Ticket t) {
            return new View(
                    t.getId(),
                    t.getCode(),
                    t.getTitle(),
                    t.getDescription(),
                    t.getCompany().getId(),
                    t.getCompany().getName(),
                    t.getRequester().getName(),
                    t.getSeverity(),
                    t.getStatus(),
                    t.getCreatedAt(),
                    t.getAssignee() == null ? null : t.getAssignee().getId(),
                    t.getAssignee() == null ? null : t.getAssignee().getName(),
                    t.getLoggedMinutes(),
                    t.getCancelledBy() == null ? null : t.getCancelledBy().getName(),
                    t.getCancelledAt(),
                    t.getClosedBy() == null ? null : t.getClosedBy().getName(),
                    t.getClosedAt()
            );
        }
    }

    public record EventView(
            Long id,
            String action,
            String detail,
            String actorName,
            Instant occurredAt
    ) {
        public static EventView of(TicketEvent e) {
            return new EventView(e.getId(), e.getAction(), e.getDetail(), e.getActor().getName(), e.getOccurredAt());
        }
    }

    public record PageView(
            List<View> content,
            long totalElements,
            int totalPages,
            int number
    ) {
        public static PageView of(Page<Ticket> page) {
            return new PageView(
                    page.getContent().stream().map(View::of).toList(),
                    page.getTotalElements(),
                    page.getTotalPages(),
                    page.getNumber()
            );
        }
    }

    public record Summary(
            long total,
            long open,
            long inProgress,
            long resolved
    ) {}
}
