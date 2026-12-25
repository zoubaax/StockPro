package ma.upf.j2ee.backend.domain;

import jakarta.persistence.*;
import jakarta.validation.constraints.*;

@Embeddable
public class Dimensions {
    @Positive
    @Column(name = "longueur_mm", nullable = false)
    private int longueurMm;

    @Positive
    @Column(name = "largeur_mm", nullable = false)
    private int largeurMm;

    @Positive
    @Column(name = "hauteur_mm", nullable = false)
    private int hauteurMm;

    protected Dimensions() {}

    public Dimensions(int longueurMm, int largeurMm, int hauteurMm) {
        this.longueurMm = longueurMm;
        this.largeurMm = largeurMm;
        this.hauteurMm = hauteurMm;
    }

    public int getLongueurMm() {
        return longueurMm;
    }

    public int getLargeurMm() {
        return largeurMm;
    }

    public int getHauteurMm() {
        return hauteurMm;
    }
}
