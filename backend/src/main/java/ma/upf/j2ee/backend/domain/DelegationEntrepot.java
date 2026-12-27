package ma.upf.j2ee.backend.domain;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "delegation_entrepot")
public class DelegationEntrepot extends EntiteVersionnee {
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "delegant_id", nullable = false)
    private Utilisateur delegant;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "delegue_id", nullable = false)
    private Utilisateur delegue;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "entrepot_id", nullable = false)
    private Entrepot entrepot;

    @Column(name = "commence_le", nullable = false, updatable = false)
    private Instant commenceLe;

    @Column(name = "expire_le", nullable = false, updatable = false)
    private Instant expireLe;

    @Column(name = "revoque_le")
    private Instant revoqueLe;

    protected DelegationEntrepot() {}

    public DelegationEntrepot(Utilisateur delegant, Utilisateur delegue, Entrepot entrepot,
                              Instant commenceLe, Instant expireLe) {
        this.delegant = delegant;
        this.delegue = delegue;
        this.entrepot = entrepot;
        this.commenceLe = commenceLe;
        this.expireLe = expireLe;
    }

    public Utilisateur getDelegant() { return delegant; }
    public Utilisateur getDelegue() { return delegue; }
    public Entrepot getEntrepot() { return entrepot; }
    public Instant getCommenceLe() { return commenceLe; }
    public Instant getExpireLe() { return expireLe; }
    public Instant getRevoqueLe() { return revoqueLe; }

    public boolean active(Instant now) {
        return revoqueLe == null && !commenceLe.isAfter(now) && expireLe.isAfter(now);
    }

    public void revoquer(Instant now) {
        if (!active(now)) throw new IllegalStateException("Delegation is not active.");
        revoqueLe = now;
    }
}
