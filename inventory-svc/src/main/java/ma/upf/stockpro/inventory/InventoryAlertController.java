package ma.upf.stockpro.inventory;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/inventory")
public class InventoryAlertController {
    private final JdbcClient db;
    public InventoryAlertController(JdbcClient db) { this.db = db; }

    public record ThresholdInput(@Positive long warehouseId,
            @NotNull @DecimalMin("-100.00") @DecimalMax("100.00") BigDecimal minimumCelsius,
            @NotNull @DecimalMin("-100.00") @DecimalMax("100.00") BigDecimal maximumCelsius,
            @NotBlank @Size(max=255) String actorSub) {}
    public record Threshold(long zoneId, long warehouseId, BigDecimal minimumCelsius,
                            BigDecimal maximumCelsius, String updatedBy, Instant updatedAt) {}
    public record TemperatureInput(@NotNull UUID eventId, @Positive long warehouseId, @Positive long zoneId,
            @NotNull @DecimalMin("-100.00") @DecimalMax("100.00") BigDecimal temperatureCelsius,
            @NotBlank @Size(max=255) String actorSub, @NotNull Instant observedAt) {}
    public record Alert(long id, String alertType, UUID sourceEventId, long warehouseId, Long zoneId,
                        String summary, Instant observedAt, Instant createdAt) {}
    public record Accepted(UUID eventId, Instant acceptedAt) {}

    @GetMapping("/cold-zones/thresholds")
    List<Threshold> thresholds(@RequestParam(required=false) List<Long> warehouseIds) {
        if (warehouseIds != null && warehouseIds.isEmpty()) return List.of();
        String sql = "select zone_id as zoneId,warehouse_id as warehouseId,minimum_celsius as minimumCelsius,"
                + "maximum_celsius as maximumCelsius,updated_by as updatedBy,updated_at as updatedAt from cold_zone_threshold";
        var query = db.sql(sql + (warehouseIds == null ? "" : " where warehouse_id in (:ids)") + " order by warehouse_id,zone_id");
        if (warehouseIds != null) query.param("ids", warehouseIds);
        return query.query(Threshold.class).list();
    }

    @PutMapping("/cold-zones/{zoneId}/threshold")
    @Transactional
    Threshold saveThreshold(@PathVariable long zoneId, @Valid @RequestBody ThresholdInput input) {
        if (input.minimumCelsius().compareTo(input.maximumCelsius()) >= 0)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Minimum temperature must be below maximum.");
        return db.sql("""
                insert into cold_zone_threshold(zone_id,warehouse_id,minimum_celsius,maximum_celsius,updated_by,updated_at)
                values(:zone,:warehouse,:minimum,:maximum,:actor,clock_timestamp())
                on conflict(zone_id) do update set warehouse_id=excluded.warehouse_id,
                    minimum_celsius=excluded.minimum_celsius,maximum_celsius=excluded.maximum_celsius,
                    updated_by=excluded.updated_by,updated_at=clock_timestamp()
                returning zone_id as zoneId,warehouse_id as warehouseId,minimum_celsius as minimumCelsius,
                    maximum_celsius as maximumCelsius,updated_by as updatedBy,updated_at as updatedAt
                """).param("zone", zoneId).param("warehouse", input.warehouseId())
                .param("minimum", input.minimumCelsius()).param("maximum", input.maximumCelsius())
                .param("actor", input.actorSub()).query(Threshold.class).single();
    }

    @PostMapping("/temperatures")
    @Transactional
    @ResponseStatus(HttpStatus.ACCEPTED)
    Accepted temperature(@Valid @RequestBody TemperatureInput input) {
        Threshold threshold = db.sql("""
                select zone_id as zoneId,warehouse_id as warehouseId,minimum_celsius as minimumCelsius,
                    maximum_celsius as maximumCelsius,updated_by as updatedBy,updated_at as updatedAt
                from cold_zone_threshold where zone_id=:zone
                """).param("zone", input.zoneId()).query(Threshold.class).optional()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT, "Configure this cold zone before sending readings."));
        if (threshold.warehouseId() != input.warehouseId())
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Zone does not belong to the selected warehouse.");
        int inserted = db.sql("""
                insert into temperature_reading(event_id,zone_id,warehouse_id,temperature_celsius,actor_sub,observed_at)
                values(:event,:zone,:warehouse,:temperature,:actor,:observed) on conflict(event_id) do nothing
                """).param("event", input.eventId()).param("zone", input.zoneId()).param("warehouse", input.warehouseId())
                .param("temperature", input.temperatureCelsius()).param("actor", input.actorSub())
                .param("observed", java.sql.Timestamp.from(input.observedAt())).update();
        if (inserted == 1 && (input.temperatureCelsius().compareTo(threshold.minimumCelsius()) < 0
                || input.temperatureCelsius().compareTo(threshold.maximumCelsius()) > 0)) {
            String summary = "Cold zone " + input.zoneId() + " temperature " + input.temperatureCelsius()
                    + "°C is outside configured range " + threshold.minimumCelsius() + "°C to "
                    + threshold.maximumCelsius() + "°C.";
            db.sql("""
                    insert into inventory_alert(alert_type,source_event_id,warehouse_id,zone_id,summary,observed_at)
                    values('COLD_ZONE_TEMPERATURE',:event,:warehouse,:zone,:summary,:observed) on conflict do nothing
                    """).param("event", input.eventId()).param("warehouse", input.warehouseId()).param("zone", input.zoneId())
                    .param("summary", summary).param("observed", java.sql.Timestamp.from(input.observedAt())).update();
        }
        return new Accepted(input.eventId(), Instant.now());
    }

    @GetMapping("/alerts")
    List<Alert> alerts(@RequestParam(required=false) List<Long> warehouseIds,
                       @RequestParam(defaultValue="0") int page, @RequestParam(defaultValue="50") int size) {
        if (page < 0 || page > 1_000_000 || size < 1 || size > 100
                || warehouseIds != null && (warehouseIds.size() > 500 || warehouseIds.stream().anyMatch(id -> id == null || id <= 0)))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid alert filter.");
        if (warehouseIds != null && warehouseIds.isEmpty()) return List.of();
        String sql = "select id,alert_type as alertType,source_event_id as sourceEventId,warehouse_id as warehouseId,"
                + "zone_id as zoneId,summary,observed_at as observedAt,created_at as createdAt from inventory_alert"
                + (warehouseIds == null ? "" : " where warehouse_id in (:ids)")
                + " order by created_at desc,id desc limit :limit offset :offset";
        var query = db.sql(sql);
        if (warehouseIds != null) query.param("ids", warehouseIds);
        return query.param("limit", size).param("offset", (long) page * size).query(Alert.class).list();
    }
}
