package ma.upf.j2ee.backend.domain;

import jakarta.persistence.*;
import jakarta.validation.constraints.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "document_article")
public class DocumentArticle extends Entite {
    @NotNull
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "article_id", nullable = false)
    private Article article;

    @Column(name = "cle_stockage", nullable = false, unique = true)
    private UUID cleStockage;

    @NotBlank
    @Size(max = 255)
    @Column(name = "nom_original", nullable = false, length = 255)
    private String nomOriginal;

    @NotBlank
    @Size(max = 32)
    @Pattern(regexp = "application/pdf|image/jpeg|image/png")
    @Column(name = "type_mime", nullable = false, length = 32)
    private String typeMime;

    @Positive
    @Max(10485760)
    @Column(name = "taille_octets", nullable = false)
    private int tailleOctets;

    @Column(name = "cree_le", nullable = false)
    private Instant creeLe;

    protected DocumentArticle() {}

    public DocumentArticle(Article article, String nomOriginal, String typeMime, int tailleOctets) {
        this.article = article;
        this.nomOriginal = nomOriginal;
        this.typeMime = typeMime;
        this.tailleOctets = tailleOctets;
        cleStockage = UUID.randomUUID();
    }

    public Article getArticle() {
        return article;
    }

    public UUID getCleStockage() {
        return cleStockage;
    }

    public String getNomOriginal() {
        return nomOriginal;
    }

    public String getTypeMime() {
        return typeMime;
    }

    public int getTailleOctets() {
        return tailleOctets;
    }

    public Instant getCreeLe() {
        return creeLe;
    }

    @PrePersist
    private void horodater() {
        creeLe = Instant.now();
    }
}
