package ma.upf.stockpro.notification;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.data.annotation.Id;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.*;

@RestController
@RequestMapping("/api/v1/notifications")
public class NotificationController {
    private final MongoTemplate db;
    public NotificationController(MongoTemplate db) { this.db = db; }

    @Document("notifications")
    @CompoundIndex(name="recipient_history", def="{'recipient':1,'createdAt':-1,'_id':-1}")
    public record Notification(@Id String id, String recipient, String title, String message,
                               Instant createdAt, Instant readAt) {}
    public record Input(@NotNull UUID eventId, @NotBlank @Size(max=255) String recipient,
                        @NotBlank @Size(max=160) String title, @NotBlank @Size(max=2000) String message) {}

    // Stable IDs make producer retries safe without exposing another recipient's history.
    @PostMapping
    @ResponseStatus(ACCEPTED)
    public org.springframework.http.ResponseEntity<Void> publish(@Valid @RequestBody Input input) {
        String id = input.eventId() + ":" + input.recipient();
        try {
            Instant created = Instant.now();
            var notice = new Notification(id, input.recipient(), input.title(), input.message(), created, null);
            var document = new org.bson.Document();
            db.getConverter().write(notice, document);
            String preview = input.title() + ": " + input.message();
            document.put("simulatedSms", new org.bson.Document("recipient", input.recipient())
                    .append("text", preview.substring(0, preview.offsetByCodePoints(0,
                            Math.min(160, preview.codePointCount(0, preview.length())))))
                    .append("sentAt", java.util.Date.from(created)));
            db.insert(document, "notifications");
            return org.springframework.http.ResponseEntity.accepted().header("X-Notification-Created", "true").build();
        } catch (org.springframework.dao.DuplicateKeyException duplicate) {
            Notification previous = db.findById(id, Notification.class);
            if (previous == null || !previous.title().equals(input.title()) || !previous.message().equals(input.message()))
                throw new ResponseStatusException(CONFLICT, "Event already exists with different content.");
        }
        return org.springframework.http.ResponseEntity.accepted().build();
    }

    @GetMapping
    public List<Notification> history(@AuthenticationPrincipal Jwt caller,
            @RequestParam(defaultValue="0") int page, @RequestParam(defaultValue="25") int size) {
        if (page < 0 || page > 10000 || size < 1 || size > 100)
            throw new ResponseStatusException(BAD_REQUEST, "Invalid pagination.");
        return db.find(Query.query(Criteria.where("recipient").is(caller.getSubject()))
            .with(Sort.by(Sort.Direction.DESC, "createdAt", "_id"))
            .skip((long)page * size).limit(size), Notification.class);
    }

    @PatchMapping("/{id}/read")
    @ResponseStatus(NO_CONTENT)
    public void markRead(@PathVariable String id, @AuthenticationPrincipal Jwt caller) {
        Query owner = Query.query(Criteria.where("_id").is(id).and("recipient").is(caller.getSubject()));
        if (!db.exists(owner, Notification.class)) throw new ResponseStatusException(NOT_FOUND);
        db.updateFirst(Query.query(Criteria.where("_id").is(id).and("recipient").is(caller.getSubject())
            .and("readAt").is(null)), Update.update("readAt", Instant.now()), Notification.class);
    }
}
