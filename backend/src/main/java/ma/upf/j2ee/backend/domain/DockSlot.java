package ma.upf.j2ee.backend.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.time.*;
import java.util.Locale;

@Embeddable
public class DockSlot {
    public static final ZoneId ZONE = ZoneId.of("Africa/Casablanca");
    public static final Duration LEAD = Duration.ofHours(1);

    @Column(name = "quai", length = 24) private String dock;
    @Column(name = "debut_quai") private Instant start;
    @Column(name = "fin_quai") private Instant end;
    @Column(name = "transporteur", length = 120) private String carrier;
    @Column(name = "email_transporteur", length = 254) private String email;
    @Column(name = "rappel_envoye") private Instant sent;

    protected DockSlot() {}

    public DockSlot(String dock, LocalDate day, LocalTime from, LocalTime to, String carrier, String email) {
        this.dock = dock.strip().toUpperCase(Locale.ROOT);
        this.start = instant(day.atTime(from));
        this.end = instant(day.atTime(to));
        if (!end.isAfter(start)) throw new IllegalArgumentException("End must be after start on the same day.");
        this.carrier = carrier.strip();
        this.email = email.strip();
    }

    private static Instant instant(LocalDateTime time) {
        var offsets = ZONE.getRules().getValidOffsets(time);
        if (offsets.size() != 1) throw new IllegalArgumentException("Choose a time outside the clock change.");
        return time.toInstant(offsets.getFirst());
    }

    public boolean reminderDue(Instant now) {
        return sent == null && !now.isBefore(start.minus(LEAD)) && now.isBefore(start);
    }

    public void markSent(Instant now) { sent = now; }
    public String dock() { return dock; }
    public Instant start() { return start; }
    public Instant end() { return end; }
    public LocalDate day() { return start.atZone(ZONE).toLocalDate(); }
    public LocalTime from() { return start.atZone(ZONE).toLocalTime(); }
    public LocalTime to() { return end.atZone(ZONE).toLocalTime(); }
    public String carrier() { return carrier; }
    public String email() { return email; }
    public Instant sent() { return sent; }
}
