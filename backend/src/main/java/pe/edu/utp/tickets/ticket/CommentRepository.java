package pe.edu.utp.tickets.ticket;

import java.util.List;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CommentRepository extends JpaRepository<TicketComment, Long> {

    @EntityGraph(attributePaths = "author")
    List<TicketComment> findByTicketIdOrderByCreatedAtAscIdAsc(Long ticketId);

    @EntityGraph(attributePaths = "author")
    List<TicketComment> findByTicketIdAndInternalFalseOrderByCreatedAtAscIdAsc(Long ticketId);
}
