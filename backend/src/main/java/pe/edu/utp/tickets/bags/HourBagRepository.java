package pe.edu.utp.tickets.bags;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface HourBagRepository extends JpaRepository<HourBag, Long> {

    @EntityGraph(attributePaths = "company")
    List<HourBag> findAllByOrderByStartsOnDescIdDesc();

    @EntityGraph(attributePaths = "company")
    List<HourBag> findByCompanyIdOrderByStartsOnDescIdDesc(Long companyId);

    /** Bags of a company that share at least one day with [from, to]; excludeId leaves out the one being edited. */
    @Query("select b from HourBag b where b.company.id = :company and b.startsOn <= :to and b.endsOn >= :from"
            + " and b.id <> :exclude order by b.startsOn")
    List<HourBag> overlapping(@Param("company") Long companyId, @Param("from") LocalDate from,
                              @Param("to") LocalDate to, @Param("exclude") Long excludeId);

    /** Bags never overlap, so a company has at most one bag on a given day. */
    default Optional<HourBag> covering(Long companyId, LocalDate day) {
        return overlapping(companyId, day, day, -1L).stream().findFirst();
    }
}
