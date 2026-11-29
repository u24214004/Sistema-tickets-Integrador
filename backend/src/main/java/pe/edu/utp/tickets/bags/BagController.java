package pe.edu.utp.tickets.bags;

import java.util.List;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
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
@RequestMapping("/api/bags")
public class BagController {

    private final HourBagService bags;
    private final CurrentUser current;

    public BagController(HourBagService bags, CurrentUser current) {
        this.bags = bags;
        this.current = current;
    }

    /** Clients always get their own company's bags, whatever companyId says. */
    @GetMapping
    public List<BagDtos.BagView> list(@AuthenticationPrincipal Jwt jwt,
                                      @RequestParam(required = false) Long companyId) {
        return bags.list(current.resolve(jwt), companyId);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public BagDtos.BagView create(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody BagDtos.BagRequest request) {
        return bags.create(current.resolve(jwt), request);
    }

    @PutMapping("/{id}")
    public BagDtos.BagView update(@AuthenticationPrincipal Jwt jwt, @PathVariable long id,
                                  @Valid @RequestBody BagDtos.BagRequest request) {
        return bags.update(current.resolve(jwt), id, request);
    }
}
