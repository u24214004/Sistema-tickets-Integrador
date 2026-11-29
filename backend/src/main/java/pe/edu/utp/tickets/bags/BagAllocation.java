package pe.edu.utp.tickets.bags;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import pe.edu.utp.tickets.hours.TimeEntry;

/**
 * Charges billable hours to a bag in the order the work happened (date, then id). Hours fit in
 * the bag until it is used up; the rest is overflow, billed separately. An entry that crosses
 * the limit is split. Pure calculation over the current entries, so it is always consistent with
 * corrections and deletions.
 */
public final class BagAllocation {

    /** How one entry was charged. */
    public record Split(int bagMinutes, int overflowMinutes) {}

    public record Result(long consumedMinutes, long remainingMinutes, long overflowMinutes,
                         Map<Long, Split> byEntry) {

        /** Share used, e.g. 0.8 for 80 %; can exceed 1 when there is overflow. */
        public double usage(int purchased) {
            return purchased == 0 ? 0 : (double) consumedMinutes / purchased;
        }
    }

    private BagAllocation() {
    }

    /** @param billable the bag's billable entries (company and dates already filtered) */
    public static Result allocate(int purchasedMinutes, List<TimeEntry> billable) {
        var ordered = billable.stream()
                .sorted(Comparator.comparing(TimeEntry::getWorkDate).thenComparing(TimeEntry::getId))
                .toList();
        var byEntry = new LinkedHashMap<Long, Split>();
        long used = 0;
        for (TimeEntry entry : ordered) {
            int left = (int) Math.max(0, purchasedMinutes - used);
            int inBag = Math.min(left, entry.getMinutes());
            byEntry.put(entry.getId(), new Split(inBag, entry.getMinutes() - inBag));
            used += entry.getMinutes();
        }
        return new Result(used, Math.max(0, purchasedMinutes - used), Math.max(0, used - purchasedMinutes), byEntry);
    }
}
