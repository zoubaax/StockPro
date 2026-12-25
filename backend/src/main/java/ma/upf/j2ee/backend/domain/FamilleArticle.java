package ma.upf.j2ee.backend.domain;

import jakarta.persistence.*;
import jakarta.validation.constraints.*;

@Entity
@Table(name = "famille_article")
public class FamilleArticle extends Entite {
    @NotBlank
    @Size(max = 100)
    @Column(name = "libelle", nullable = false, unique = true, length = 100)
    private String libelle;

    protected FamilleArticle() {}

    public FamilleArticle(String libelle) {
        this.libelle = libelle;
    }

    public String getLibelle() {
        return libelle;
    }
}
