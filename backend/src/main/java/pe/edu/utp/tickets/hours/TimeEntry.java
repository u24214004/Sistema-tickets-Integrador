package pe.edu.utp.tickets.hours;

import java.time.Instant;
import java.time.LocalDate;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import org.apache.commons.lang3.StringUtils;
import pe.edu.utp.tickets.auth.AppUser;
import pe.edu.utp.tickets.ticket.Ticket;

/** Work an internal consultant did on a ticket, in quarter-hour steps. */
@Entity
@Table(name = "time_entries")
public class TimeEntry {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "ticket_id", nullable = false, updatable = false)
    private Ticket ticket;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "consultant_id", nullable = false, updatable = false)
    private AppUser consultant;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "created_by", nullable = false, updatable = false)
    private AppUser createdBy;

    @Column(name = "work_date", nullable = false)
    private LocalDate workDate;

    @Column(nullable = false)
    private int minutes;

    @Column(nullable = false, length = 500)
    private String description;

    @Column(nullable = false)
    private boolean billable;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected TimeEntry() {
    }

    public TimeEntry(Ticket ticket, AppUser consultant, AppUser createdBy, LocalDate workDate, int minutes,
                     String description, boolean billable) {
        this.ticket = ticket;
        this.consultant = consultant;
        this.createdBy = createdBy;
        this.createdAt = Instant.now();
        update(workDate, minutes, description, billable);
    }

    public void update(LocalDate workDate, int minutes, String description, boolean billable) {
        this.workDate = workDate;
        this.minutes = minutes;
        this.description = StringUtils.normalizeSpace(description);
        this.billable = billable;
        this.updatedAt = Instant.now();
    }

    public Long getId() {
        return id;
    }

    public Ticket getTicket() {
        return ticket;
    }

    public AppUser getConsultant() {
        return consultant;
    }

    public AppUser getCreatedBy() {
        return createdBy;
    }

    public LocalDate getWorkDate() {
        return workDate;
    }

    public int getMinutes() {
        return minutes;
    }

    public String getDescription() {
        return description;
    }

    public boolean isBillable() {
        return billable;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
