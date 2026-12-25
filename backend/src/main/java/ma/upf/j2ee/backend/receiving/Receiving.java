package ma.upf.j2ee.backend.receiving;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import ma.upf.j2ee.backend.domain.TypeEmplacement;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public final class Receiving {
    private Receiving() {}

    public record Notice(@NotBlank @Size(max = 80) String reference, @Positive long warehouseId,
                         @Positive long clientId, @NotNull LocalDate due, Long operatorId,
                         @NotEmpty @Size(max = 50) List<@NotNull @Valid Expected> lines) {}

    public record Expected(@Positive long lotId, @Positive int quantity, @NotNull TypeEmplacement storage) {}

    public record Check(@Positive long lineId, @NotNull @PositiveOrZero Integer received,
                        @NotNull @PositiveOrZero Integer rejected, @Size(max = 500) String reason) {
        public int accepted() { return received - rejected; }
    }

    public record Inspection(@NotEmpty @Size(max = 50) List<@NotNull @Valid Check> checks,
                             @Size(max = 500) List<@NotNull @Valid Placement> placements) {}

    public record Placement(@Positive long lineId, @Positive long locationId, @NotBlank String path,
                            @Positive int quantity) {}

    public record Line(long id, String article, String lot, LocalDate expiry, TypeEmplacement storage,
                       int expected, Integer received, Integer rejected, String reason) {}

    public record Booking(@NotNull @PositiveOrZero Long version,
                          @NotBlank @Pattern(regexp = "[A-Za-z0-9_-]{1,24}") String dock,
                          @NotNull LocalDate day, @NotBlank String from, @NotBlank String to,
                          @NotBlank @Size(max = 120) String carrier,
                          @NotBlank @Email @Size(max = 254) String email) {}

    public record Appointment(String dock, String from, String to, String carrier, String email,
                              Instant reminderAt, Instant sentAt, Instant startsAt) {}

    public record Receipt(long id, String reference, String warehouse, String client, Long operatorId,
                          LocalDate due, Instant completedAt, long version, Appointment slot,
                          List<Line> lines, List<Placement> placements) {}
}
