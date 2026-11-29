package pe.edu.utp.tickets.bags;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import pe.edu.utp.tickets.hours.TimeEntry;

class BagAllocationTest {

    private static final LocalDate D1 = LocalDate.of(2026, 11, 2);
    private static final LocalDate D2 = LocalDate.of(2026, 11, 3);

    @Test
    void hoursWithinTheBagLeaveABalance() {
        var result = BagAllocation.allocate(240, List.of(entry(1, D1, 60), entry(2, D2, 90)));

        assertThat(result.consumedMinutes()).isEqualTo(150);
        assertThat(result.remainingMinutes()).isEqualTo(90);
        assertThat(result.overflowMinutes()).isZero();
        assertThat(result.usage(240)).isEqualTo(0.625);
    }

    @Test
    void theEntryThatCrossesTheLimitIsSplitAndLaterOnesAreOverflow() {
        var result = BagAllocation.allocate(120, List.of(entry(1, D1, 90), entry(2, D1, 60), entry(3, D2, 30)));

        assertThat(result.byEntry().get(1L)).isEqualTo(new BagAllocation.Split(90, 0));
        assertThat(result.byEntry().get(2L)).isEqualTo(new BagAllocation.Split(30, 30));
        assertThat(result.byEntry().get(3L)).isEqualTo(new BagAllocation.Split(0, 30));
        assertThat(result.remainingMinutes()).isZero();
        assertThat(result.overflowMinutes()).isEqualTo(60);
    }

    @Test
    void earlierWorkIsChargedFirstWhateverTheInputOrder() {
        // Entry 9 was typed in later but the work happened first: it gets the bag.
        var result = BagAllocation.allocate(60, List.of(entry(1, D2, 60), entry(9, D1, 60)));

        assertThat(result.byEntry().get(9L).bagMinutes()).isEqualTo(60);
        assertThat(result.byEntry().get(1L).overflowMinutes()).isEqualTo(60);
    }

    @Test
    void anEmptyBagHasEverythingLeft() {
        var result = BagAllocation.allocate(600, List.of());

        assertThat(result.remainingMinutes()).isEqualTo(600);
        assertThat(result.usage(600)).isZero();
    }

    private static TimeEntry entry(long id, LocalDate day, int minutes) {
        var entry = new TimeEntry(null, null, null, day, minutes, "Trabajo", true);
        ReflectionTestUtils.setField(entry, "id", id);
        return entry;
    }
}
