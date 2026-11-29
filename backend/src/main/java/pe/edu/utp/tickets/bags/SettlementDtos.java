package pe.edu.utp.tickets.bags;

import java.time.LocalDate;
import java.util.List;

public final class SettlementDtos {

    private SettlementDtos() {
    }

    /**
     * @param bagMinutes      billable minutes charged to a bag this month
     * @param overflowMinutes billable minutes beyond the bag, or with no bag, billed separately
     */
    public record Totals(long totalMinutes, long billableMinutes, long nonBillableMinutes, long bagMinutes,
                         long overflowMinutes) {}

    /** @param bagName null for non-billable work; "Sin bolsa" when no bag covered the day */
    public record Row(
            Long entryId,
            LocalDate workDate,
            String ticketCode,
            String ticketTitle,
            String consultantName,
            String description,
            int minutes,
            boolean billable,
            String bagName,
            int bagMinutes,
            int overflowMinutes
    ) {}

    public record Settlement(
            Long companyId,
            String companyName,
            String companyRuc,
            String month,
            LocalDate from,
            LocalDate to,
            Totals totals,
            List<BagDtos.BagView> bags,
            List<Row> rows
    ) {}
}
