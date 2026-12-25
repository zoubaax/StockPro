package ma.upf.j2ee.backend.orders;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import ma.upf.j2ee.backend.catalog.Catalog.Option;
import ma.upf.j2ee.backend.domain.AdresseLivraison;
import ma.upf.j2ee.backend.domain.Expedition;
import ma.upf.j2ee.backend.domain.CommandeSortie;

import java.io.Serializable;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public final class Orders {
    private Orders() {}

    public record Context(String client, List<Option> warehouses) {}
    public record Product(long id, String reference, String designation) {}
    public record Item(@Positive long articleId, @Positive int quantity) {}
    public record Selection(@Positive long warehouseId, @NotEmpty @Size(max=50) List<@NotNull @Valid Item> items) {}
    public record Line(long articleId, String reference, String designation, int quantity) implements Serializable {}
    public record Basket(UUID token, long warehouseId, String warehouse, List<Line> lines) implements Serializable {}
    public record Delivery(@NotNull UUID token, @NotNull @Valid AdresseLivraison address,
                           @NotBlank @Size(max=120) String carrier) {}
    public record Review(Basket basket, AdresseLivraison address, String carrier) implements Serializable {}
    public record Confirmation(@NotNull UUID token) {}
    public record Allocation(String reference, String lot, LocalDate expiry, long quantity) {}
    public record PackingAlert(long parcelId, Instant sentAt) {}
    public record Tracking(String carrier, String trackingNumber, Instant departedAt) {
        static Tracking from(Expedition shipment) {
            return new Tracking(shipment.getCarrier(), shipment.getTrackingNumber(), shipment.getDepartedAt());
        }
    }
    public record Summary(long id, Instant created, CommandeSortie.Statut status, String warehouse,
                          List<Line> lines, AdresseLivraison address, String carrier,
                          Instant queuedAt, Instant expiresAt, List<Allocation> allocations, List<PackingAlert> packingAlerts,
                          Tracking shipment) {}
}
