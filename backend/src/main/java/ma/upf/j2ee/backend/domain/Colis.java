package ma.upf.j2ee.backend.domain;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.*;

@Entity
@Table(name = "colis")
public class Colis extends Entite {
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    private CommandeSortie commande;
    @Column(name = "poids_theorique") private long expected;
    @Column(name = "poids_mesure") private long measured;
    @Column(name = "controle_le") private Instant checkedAt;
    @Column(name = "controle_par") private long checkedBy;
    @Column(columnDefinition = "text") private String motif;
    @Column(length = 500) private String justification;
    @Column(name = "libere_par") private Long releasedBy;
    @Column(name = "libere_le") private Instant releasedAt;
    @Column(name = "alerte_le") private Instant alertedAt;
    @ElementCollection
    @CollectionTable(name = "contenu_colis", joinColumns = @JoinColumn(name = "colis_id"))
    @OrderBy("lineId")
    private List<Content> contents = new ArrayList<>();

    @Embeddable
    public record Content(@Column(name = "ligne_id") long lineId,
                          @Column(name = "quantite") int quantity,
                          @Column(name = "poids_g") long grams,
                          @Column(name = "classe_danger", length = 32) String hazard) {}

    protected Colis() {}

    public Colis(CommandeSortie order, List<Content> items, long expected, long measured, long actor, String reason) {
        commande = order;
        contents.addAll(items);
        this.expected = expected;
        this.measured = measured;
        checkedAt = Instant.now();
        checkedBy = actor;
        motif = reason;
    }

    public boolean blocked() { return motif != null && releasedAt == null; }

    public void release(long actor, String reason) {
        if (!blocked() || reason == null || reason.isBlank()) throw new IllegalStateException();
        justification = reason.strip();
        releasedBy = actor;
        releasedAt = Instant.now();
    }

    public List<Content> contents() { return List.copyOf(contents); }
    public long expected() { return expected; }
    public long measured() { return measured; }
    public String reason() { return motif; }
    public String justification() { return justification; }
    public Instant releasedAt() { return releasedAt; }
}
