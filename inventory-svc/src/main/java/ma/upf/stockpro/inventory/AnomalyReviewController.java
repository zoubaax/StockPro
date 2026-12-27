package ma.upf.stockpro.inventory;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/inventory/anomalies")
public class AnomalyReviewController {
    private static final Set<String> STATUSES = Set.of("DECLAREE", "EN_VERIFICATION", "CORRIGEE", "REJETEE", "CLOTUREE");
    private final JdbcClient db;

    public AnomalyReviewController(JdbcClient db) { this.db = db; }

    public record Anomaly(UUID eventId, long warehouseId, Long locationId, Long articleId, String type,
                          String description, String actorSub, Instant observedAt, Instant receivedAt,
                          String status, long version, Instant updatedAt, String resolutionNote,
                          String closedBy, Instant closedAt) {}
    public record Page(List<Anomaly> items, boolean more) {}
    public record TransitionInput(@Min(0) long version,
            @NotBlank @Pattern(regexp="EN_VERIFICATION|CORRIGEE|REJETEE|CLOTUREE") String status,
            @NotBlank @Size(max=500) String note, @NotBlank @Size(max=255) String actorSub) {}
    public record Transition(long id, UUID anomalyId, String fromStatus, String toStatus, String actorSub,
                             String note, Instant occurredAt) {}

    @GetMapping
    Page anomalies(@RequestParam(defaultValue="") String status, @RequestParam(defaultValue="") String q,
                   @RequestParam(required=false) List<Long> warehouseIds,
                   @RequestParam(defaultValue="0") int page, @RequestParam(defaultValue="25") int size) {
        validateFilter(status, q, page, size, warehouseIds);
        if (warehouseIds != null && warehouseIds.isEmpty()) return new Page(List.of(), false);
        StringBuilder sql = new StringBuilder(select()).append(" where 1=1");
        if (!status.isBlank()) sql.append(" and status=:status");
        if (!q.isBlank()) sql.append(" and strpos(lower(concat_ws(' ',anomaly_type,description,actor_sub)),lower(:q))>0");
        if (warehouseIds != null) sql.append(" and warehouse_id in (:warehouseIds)");
        sql.append(" order by received_at desc,event_id desc limit :limit offset :offset");
        var query = db.sql(sql.toString());
        if (!status.isBlank()) query.param("status", status);
        if (!q.isBlank()) query.param("q", q.strip());
        if (warehouseIds != null) query.param("warehouseIds", warehouseIds);
        query.param("limit", size + 1).param("offset", (long) page * size);
        List<Anomaly> rows = query.query(Anomaly.class).list();
        return new Page(rows.stream().limit(size).toList(), rows.size() > size);
    }

    @GetMapping("/{id}")
    Anomaly detail(@PathVariable UUID id) { return find(id); }

    @GetMapping("/{id}/history")
    List<Transition> history(@PathVariable UUID id) {
        find(id);
        return db.sql("""
                select id,anomaly_id as anomalyId,from_status as fromStatus,to_status as toStatus,
                       actor_sub as actorSub,note,occurred_at as occurredAt
                from anomaly_transition where anomaly_id=:id order by occurred_at,id
                """).param("id", id).query(Transition.class).list();
    }

    @PostMapping("/{id}/transitions")
    @Transactional
    Anomaly transition(@PathVariable UUID id, @Valid @RequestBody TransitionInput input) {
        Anomaly before = db.sql(select() + " where event_id=:id for update").param("id", id)
                .query(Anomaly.class).optional().orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Anomaly not found."));
        if (before.version() != input.version()) throw new ResponseStatusException(HttpStatus.CONFLICT, "Anomaly changed. Reload it.");
        if (!allowed(before.status(), input.status()))
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Invalid anomaly status transition.");
        var after = db.sql("""
                update inventory_anomaly set status=:status,version=version+1,updated_at=clock_timestamp(),
                    resolution_note=case when :status in ('CORRIGEE','REJETEE') then :note else resolution_note end,
                    closed_by=case when :status='CLOTUREE' then :actor else closed_by end,
                    closed_at=case when :status='CLOTUREE' then clock_timestamp() else closed_at end
                where event_id=:id and version=:version returning
                event_id as eventId,warehouse_id as warehouseId,location_id as locationId,article_id as articleId,
                anomaly_type as type,description,actor_sub as actorSub,observed_at as observedAt,received_at as receivedAt,
                status,version,updated_at as updatedAt,resolution_note as resolutionNote,closed_by as closedBy,closed_at as closedAt
                """).param("status", input.status()).param("note", input.note().strip()).param("actor", input.actorSub())
                .param("id", id).param("version", input.version()).query(Anomaly.class).optional()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT, "Anomaly changed. Reload it."));
        db.sql("""
                insert into anomaly_transition(anomaly_id,from_status,to_status,actor_sub,note)
                values(:id,:from,:to,:actor,:note)
                """).param("id", id).param("from", before.status()).param("to", input.status())
                .param("actor", input.actorSub()).param("note", input.note().strip()).update();
        return after;
    }

    private String select() {
        return """
                select event_id as eventId,warehouse_id as warehouseId,location_id as locationId,article_id as articleId,
                    anomaly_type as type,description,actor_sub as actorSub,observed_at as observedAt,received_at as receivedAt,
                    status,version,updated_at as updatedAt,resolution_note as resolutionNote,closed_by as closedBy,closed_at as closedAt
                from inventory_anomaly
                """;
    }

    private Anomaly find(UUID id) {
        return db.sql(select() + " where event_id=:id").param("id", id).query(Anomaly.class).optional()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Anomaly not found."));
    }

    private boolean allowed(String from, String to) {
        return switch (from) {
            case "DECLAREE" -> to.equals("EN_VERIFICATION");
            case "EN_VERIFICATION" -> to.equals("CORRIGEE") || to.equals("REJETEE");
            case "CORRIGEE", "REJETEE" -> to.equals("CLOTUREE");
            default -> false;
        };
    }

    private void validateFilter(String status, String q, int page, int size, List<Long> warehouseIds) {
        if ((!status.isBlank() && !STATUSES.contains(status)) || q.length() > 120 || page < 0 || size < 1 || size > 100
                || page > 1_000_000 || warehouseIds != null && (warehouseIds.size() > 500 || warehouseIds.stream().anyMatch(id -> id == null || id <= 0)))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid anomaly filter.");
    }
}
