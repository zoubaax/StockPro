package ma.upf.j2ee.backend.domain;

import jakarta.persistence.DiscriminatorValue;
import jakarta.persistence.Entity;

@Entity
@DiscriminatorValue("TRANSFERT")
public class Transfert extends MouvementStock {
    protected Transfert() {}

    public Transfert(Lot lot, Emplacement source, Emplacement destination, int quantite, String auteurSub) {
        super(lot, source, destination, quantite, auteurSub);
    }
}
