package ma.upf.j2ee.backend.domain;

import jakarta.persistence.DiscriminatorValue;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.JoinColumn;

@Entity
@DiscriminatorValue("ENTREE")
public class Entree extends MouvementStock {
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "ligne_reception_id", updatable = false)
    private LigneReception ligne;

    public Entree(LigneReception ligne, Emplacement destination, int quantite, String auteurSub) {
        this(ligne.getLot(), destination, quantite, auteurSub);
        this.ligne = ligne;
    }

    protected Entree() {}

    public Entree(Lot lot, Emplacement destination, int quantite, String auteurSub) {
        super(lot, null, destination, quantite, auteurSub);
    }
}
