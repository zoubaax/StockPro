package ma.upf.stockpro.inventory;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.Instant;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jms.core.JmsTemplate;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/inventory")
public class InventoryIntakeController {
    private static final String QUEUE = "inventory.intake";
    private final JmsTemplate jms;
    private final ObjectMapper json;

    public InventoryIntakeController(JmsTemplate jms, ObjectMapper json) {
        this.jms = jms;
        this.json = json;
    }

    public record CountInput(@NotNull UUID eventId, @Positive long warehouseId, @Positive long locationId,
                      @Positive long articleId, @Min(0) int expectedQuantity, @Min(0) int countedQuantity,
                      @NotBlank @Size(max=255) String actorSub, @NotNull Instant observedAt) {}
    public record AnomalyInput(@NotNull UUID eventId, @Positive long warehouseId, Long locationId, Long articleId,
                        @NotBlank @Pattern(regexp="CASSE|ECART|EMPLACEMENT_VIDE") String type,
                        @NotBlank @Size(max=500) String description, @NotBlank @Size(max=255) String actorSub,
                        @NotNull Instant observedAt) {}
    public record Envelope(String kind, Object data) {}
    public record Accepted(UUID eventId, Instant queuedAt) {}

    @PostMapping("/counts")
    @ResponseStatus(HttpStatus.ACCEPTED)
    Accepted count(@Valid @RequestBody CountInput input) {
        enqueue(new Envelope("COUNT", input));
        return new Accepted(input.eventId(), Instant.now());
    }

    @PostMapping("/anomalies")
    @ResponseStatus(HttpStatus.ACCEPTED)
    Accepted anomaly(@Valid @RequestBody AnomalyInput input) {
        if (input.locationId() != null && input.locationId() <= 0 || input.articleId() != null && input.articleId() <= 0)
            throw new org.springframework.web.server.ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid optional IDs.");
        enqueue(new Envelope("ANOMALY", input));
        return new Accepted(input.eventId(), Instant.now());
    }

    private void enqueue(Envelope event) {
        try {
            jms.convertAndSend(QUEUE, json.writeValueAsString(event));
        } catch (JsonProcessingException ex) {
            throw new org.springframework.web.server.ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid event.");
        }
    }
}
