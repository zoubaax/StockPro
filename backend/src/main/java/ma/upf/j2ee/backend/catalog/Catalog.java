package ma.upf.j2ee.backend.catalog;

import jakarta.validation.constraints.*;
import ma.upf.j2ee.backend.domain.TypeEmplacement;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public final class Catalog {
    private Catalog() {}

    public record Option(long id, String name) {}

    public record ArticleInput(@Positive long clientId, @NotBlank @Size(max=80) String reference,
            @NotBlank @Size(max=200) String designation, @Positive int lengthMm, @Positive int widthMm,
            @Positive int heightMm, @Positive long weightG, @Size(max=32) String hazard,
            @NotBlank @Size(max=80) String lot, LocalDate expiry, @Size(max=2) String origin,
            Long version, Long lotId, Long lotVersion, @Min(0) int reorderPoint) {}

    public record LotInput(@NotBlank @Size(max=80) String lot, LocalDate expiry,
                           @Size(max=2) String origin, @NotNull Long version) {}

    public record Row(long id, long clientId, String client, String reference, String designation,
            int lengthMm, int widthMm, int heightMm, long weightG, String hazard, long version,
            Long lotId, String lot, LocalDate expiry, String origin, Long lotVersion, String location,
            int quantity, int reserved, boolean archived, int reorderPoint, boolean customsHold) {}

    public record Filter(String reference, Long client, String lot, String location, LocalDate expiry,
                         Integer quantity, boolean archived, int page, int size) {}

    public record Page<T>(List<T> items, boolean more) {}

    public record SiteInput(@NotBlank @Size(max=40) String code, @Size(max=120) String name,
            TypeEmplacement type, long volumeMm3, long weightG, Long version) {}

    public record Site(long id, String code, String name, List<ZoneRow> zones) {}
    public record ZoneRow(long id, String code, List<Option> aisles) {}
    public record Location(long id, String zone, String aisle, String code, TypeEmplacement type,
                           long volumeMm3, long weightG, boolean blocked, long version) {}

    public record Event(String kind, Instant time, String lot, Integer quantity, String source, String destination,
                        Long warehouse, Long location, Integer expected, String type, String status) {}
    public record Document(long id, String name, String mime, int size) {}
}
