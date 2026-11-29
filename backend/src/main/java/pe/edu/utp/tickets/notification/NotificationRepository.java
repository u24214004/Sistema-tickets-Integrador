package pe.edu.utp.tickets.notification;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

public interface NotificationRepository extends JpaRepository<Notification, Long> {

    List<Notification> findTop50ByStatusAndAttemptsLessThanOrderByIdAsc(NotificationStatus status, int attempts);

    List<Notification> findByTicketIdOrderByIdAsc(Long ticketId);

    List<Notification> findByBagIdOrderByIdAsc(Long bagId);
}
