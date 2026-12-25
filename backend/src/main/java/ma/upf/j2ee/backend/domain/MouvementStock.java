package ma.upf.j2ee.backend.domain;

import jakarta.persistence.*;
import jakarta.validation.constraints.*;
import java.time.Instant;

@Entity
@Table(name = "mouvement_stock")
@Inheritance(strategy = InheritanceType.SINGLE_TABLE)
@DiscriminatorColumn(name = "type_mouvement", length = 16)
@NamedQuery(name = "MouvementStock.historique",
        query = "select m from MouvementStock m where m.lot.article.id = :articleId "
                + "and m.lot.article.client.id = :clientId order by m.valideLe desc, m.id desc")
public abstract class MouvementStock extends Entite {
    @NotNull
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "lot_id", nullable = false)
    private Lot lot;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "source_id")
    private Emplacement source;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "destination_id")
    private Emplacement destination;

    @Positive
    @Column(name = "quantite", nullable = false)
    private int quantite;

    @NotBlank
    @Size(max = 255)
    @Column(name = "auteur_sub", nullable = false, length = 255)
    private String auteurSub;

    @Column(name = "valide_le", nullable = false)
    private Instant valideLe;

    protected MouvementStock() {}

    protected MouvementStock(Lot lot,
            Emplacement source,
            Emplacement destination,
            int quantite,
            String auteurSub) {
        this.lot = lot;
        this.source = source;
        this.destination = destination;
        this.quantite = quantite;
        this.auteurSub = auteurSub;
    }

    public Lot getLot() {
        return lot;
    }

    public Emplacement getSource() {
        return source;
    }

    public Emplacement getDestination() {
        return destination;
    }

    public int getQuantite() {
        return quantite;
    }

    public String getAuteurSub() {
        return auteurSub;
    }

    public Instant getValideLe() {
        return valideLe;
    }

    @PrePersist
    private void horodater() {
        valideLe = Instant.now();
    }
}
