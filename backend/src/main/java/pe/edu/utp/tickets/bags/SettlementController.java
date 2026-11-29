package pe.edu.utp.tickets.bags;

import java.io.IOException;
import java.time.YearMonth;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import pe.edu.utp.tickets.auth.CurrentUser;

@RestController
@RequestMapping("/api/settlements")
public class SettlementController {

    private static final MediaType XLSX =
            MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");

    private final SettlementService settlements;
    private final SettlementExcelWriter excel;
    private final CurrentUser current;

    public SettlementController(SettlementService settlements, SettlementExcelWriter excel, CurrentUser current) {
        this.settlements = settlements;
        this.excel = excel;
        this.current = current;
    }

    /** @param month as 2026-11 */
    @GetMapping
    public SettlementDtos.Settlement settle(@AuthenticationPrincipal Jwt jwt,
                                            @RequestParam(required = false) Long companyId,
                                            @RequestParam @DateTimeFormat(pattern = "yyyy-MM") YearMonth month) {
        return settlements.settle(current.resolve(jwt), companyId, month);
    }

    @GetMapping("/export.xlsx")
    public ResponseEntity<byte[]> export(@AuthenticationPrincipal Jwt jwt,
                                         @RequestParam(required = false) Long companyId,
                                         @RequestParam @DateTimeFormat(pattern = "yyyy-MM") YearMonth month)
            throws IOException {
        var settlement = settlements.settle(current.resolve(jwt), companyId, month);
        String file = "liquidacion-" + settlement.companyRuc() + "-" + settlement.month() + ".xlsx";
        return ResponseEntity.ok()
                .contentType(XLSX)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(file).build().toString())
                .body(excel.write(settlement));
    }
}
