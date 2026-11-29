package pe.edu.utp.tickets.bags;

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
import pe.edu.utp.tickets.company.Company;

/** Hours a company bought for a period (both dates included). */
@Entity
@Table(name = "hour_bags")
public class HourBag {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "company_id", nullable = false, updatable = false)
    private Company company;

    @Column(nullable = false, length = 100)
    private String name;

    @Column(nullable = false)
    private int minutes;

    @Column(name = "starts_on", nullable = false)
    private LocalDate startsOn;

    @Column(name = "ends_on", nullable = false)
    private LocalDate endsOn;

    @Column(length = 500)
    private String notes;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "created_by", nullable = false, updatable = false)
    private AppUser createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "alert80_sent_at")
    private Instant alert80SentAt;

    @Column(name = "alert100_sent_at")
    private Instant alert100SentAt;

    protected HourBag() {
    }

    public HourBag(Company company, AppUser createdBy, String name, int minutes, LocalDate startsOn,
                   LocalDate endsOn, String notes) {
        this.company = company;
        this.createdBy = createdBy;
        this.createdAt = Instant.now();
        update(name, minutes, startsOn, endsOn, notes);
    }

    public void update(String name, int minutes, LocalDate startsOn, LocalDate endsOn, String notes) {
        this.name = StringUtils.normalizeSpace(name);
        this.minutes = minutes;
        this.startsOn = startsOn;
        this.endsOn = endsOn;
        this.notes = StringUtils.trimToNull(notes);
    }

    public boolean covers(LocalDate day) {
        return !day.isBefore(startsOn) && !day.isAfter(endsOn);
    }

    public Long getId() {
        return id;
    }

    public Company getCompany() {
        return company;
    }

    public String getName() {
        return name;
    }

    public int getMinutes() {
        return minutes;
    }

    public LocalDate getStartsOn() {
        return startsOn;
    }

    public LocalDate getEndsOn() {
        return endsOn;
    }

    public String getNotes() {
        return notes;
    }

    public Instant getAlert80SentAt() {
        return alert80SentAt;
    }

    public Instant getAlert100SentAt() {
        return alert100SentAt;
    }

    public void setAlert80SentAt(Instant value) {
        this.alert80SentAt = value;
    }

    public void setAlert100SentAt(Instant value) {
        this.alert100SentAt = value;
    }
}
