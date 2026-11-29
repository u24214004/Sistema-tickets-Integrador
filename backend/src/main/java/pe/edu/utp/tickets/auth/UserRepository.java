package pe.edu.utp.tickets.auth;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

public interface UserRepository extends JpaRepository<AppUser, Long> {

    Optional<AppUser> findByEmail(String email);

    /** Active users with that role: deactivated accounts are never offered or notified. */
    List<AppUser> findByRoleAndActiveTrueOrderByName(Role role);

    boolean existsByEmail(String email);

    boolean existsByEmailAndIdNot(String email, Long id);
}
