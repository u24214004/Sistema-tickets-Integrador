package pe.edu.utp.tickets.hours;

import java.time.LocalDate;
import java.util.List;

import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import pe.edu.utp.tickets.auth.CurrentUser;

@RestController
@RequestMapping("/api")
public class TimeEntryController {

    private final TimeEntryService hours;
    private final CurrentUser current;

    public TimeEntryController(TimeEntryService hours, CurrentUser current) {
        this.hours = hours;
        this.current = current;
    }

    @GetMapping("/tickets/{id}/time-entries")
    public TimeEntryDtos.TicketHours forTicket(@AuthenticationPrincipal Jwt jwt, @PathVariable long id) {
        return hours.forTicket(current.resolve(jwt), id);
    }

    @PostMapping("/tickets/{id}/time-entries")
    @ResponseStatus(HttpStatus.CREATED)
    public TimeEntryDtos.EntryView log(@AuthenticationPrincipal Jwt jwt, @PathVariable long id,
                                       @Valid @RequestBody TimeEntryDtos.EntryRequest request) {
        return hours.log(current.resolve(jwt), id, request);
    }

    @PutMapping("/time-entries/{id}")
    public TimeEntryDtos.EntryView update(@AuthenticationPrincipal Jwt jwt, @PathVariable long id,
                                          @Valid @RequestBody TimeEntryDtos.EntryRequest request) {
        return hours.update(current.resolve(jwt), id, request);
    }

    @DeleteMapping("/time-entries/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@AuthenticationPrincipal Jwt jwt, @PathVariable long id) {
        hours.delete(current.resolve(jwt), id);
    }

    @GetMapping("/time-entries/mine")
    public List<TimeEntryDtos.EntryView> mine(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to
    ) {
        return hours.mine(current.resolve(jwt), from, to);
    }
}
