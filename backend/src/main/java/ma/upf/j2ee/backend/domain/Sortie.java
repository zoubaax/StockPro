package ma.upf.j2ee.backend.domain;

import jakarta.persistence.DiscriminatorValue;
import jakarta.persistence.Entity;

@Entity
@DiscriminatorValue("SORTIE")
public class Sortie extends MouvementStock {
    protected Sortie() {}

    public Sortie(Lot lot, Emplacement source, int quantite, String auteurSub) {
        super(lot, source, null, quantite, auteurSub);
    }
}
