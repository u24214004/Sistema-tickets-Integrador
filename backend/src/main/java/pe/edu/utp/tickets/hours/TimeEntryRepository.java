package pe.edu.utp.tickets.hours;

import java.time.LocalDate;
import java.util.List;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface TimeEntryRepository extends JpaRepository<TimeEntry, Long> {

    @EntityGraph(attributePaths = "consultant")
    List<TimeEntry> findByTicketIdOrderByWorkDateDescIdDesc(Long ticketId);

    @EntityGraph(attributePaths = "ticket")
    List<TimeEntry> findByConsultantIdAndWorkDateBetweenOrderByWorkDateAscIdAsc(
            Long consultantId, LocalDate from, LocalDate to);

    /** Entries on the tickets of a company between two days (both included), in the order work happened. */
    @EntityGraph(attributePaths = {"ticket", "consultant"})
    @Query("select e from TimeEntry e where e.ticket.company.id = :company and e.workDate between :from and :to"
            + " order by e.workDate, e.id")
    List<TimeEntry> forCompany(@Param("company") Long companyId, @Param("from") LocalDate from,
                               @Param("to") LocalDate to);

    /** Minutes a consultant already has on a day, leaving out the entry being edited (or none: -1). */
    @Query("select coalesce(sum(e.minutes), 0) from TimeEntry e"
            + " where e.consultant.id = :consultant and e.workDate = :day and e.id <> :exclude")
    long minutesOnDay(@Param("consultant") Long consultantId, @Param("day") LocalDate day,
                      @Param("exclude") Long excludeId);
}
