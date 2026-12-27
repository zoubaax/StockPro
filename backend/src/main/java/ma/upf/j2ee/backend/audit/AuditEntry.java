package ma.upf.j2ee.backend.audit;

import jakarta.persistence.*;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Instant;

@Entity
@Table(name = "audit_log")
public class AuditEntry {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @NotBlank @Size(max = 255)
    @Column(name = "actor_sub", nullable = false, length = 255)
    private String actorSub;

    @NotBlank @Size(max = 80)
    @Column(name = "event_action", nullable = false, length = 80)
    private String action;

    @NotBlank @Size(max = 120)
    @Column(name = "entity_type", nullable = false, length = 120)
    private String entityType;

    @Column(name = "entity_id")
    private Long entityId;

    @Column(name = "occurred_at", nullable = false, updatable = false)
    private Instant occurredAt;

    @NotBlank @Size(max = 64)
    @Column(name = "ip_address", nullable = false, length = 64)
    private String ipAddress;

    protected AuditEntry() {}

    public AuditEntry(String actorSub, String action, String entityType, Long entityId, String ipAddress) {
        this.actorSub = actorSub;
        this.action = action;
        this.entityType = entityType;
        this.entityId = entityId;
        this.ipAddress = ipAddress;
        this.occurredAt = Instant.now();
    }

    public Long getId() { return id; }
    public String getActorSub() { return actorSub; }
    public String getAction() { return action; }
    public String getEntityType() { return entityType; }
    public Long getEntityId() { return entityId; }
    public Instant getOccurredAt() { return occurredAt; }
    public String getIpAddress() { return ipAddress; }
}
