package ma.upf.j2ee.backend.domain;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "vague")
public class Vague extends EntiteVersionnee {
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    private Entrepot entrepot;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    private Utilisateur preparateur;
    @Column(name = "cree_le", nullable = false)
    private Instant creeLe;
    @Column(name = "terminee_le")
    private Instant termineeLe;

    protected Vague() {}

    public Vague(Entrepot entrepot, Utilisateur preparateur) {
        this.entrepot = entrepot;
        this.preparateur = preparateur;
        creeLe = Instant.now();
    }

    public void terminer() {
        if (termineeLe != null) throw new IllegalStateException();
        termineeLe = Instant.now();
    }

    public Entrepot getEntrepot() { return entrepot; }
    public Utilisateur getPreparateur() { return preparateur; }
    public Instant getCreeLe() { return creeLe; }
    public Instant getTermineeLe() { return termineeLe; }
}
