package ma.upf.j2ee.backend.domain;

import jakarta.persistence.*;
import jakarta.validation.constraints.*;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "lot", uniqueConstraints = @UniqueConstraint(columnNames = {"article_id", "numero"}))
public class Lot extends EntiteVersionnee {
    @NotNull
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "article_id", nullable = false)
    private Article article;

    @NotBlank
    @Size(max = 80)
    @Column(name = "numero", nullable = false, length = 80)
    private String numero;

    @Column(name = "dluo")
    private LocalDate dluo;

    @Size(max = 2)
    @Column(name = "origine", length = 2)
    private String origine;

    @OneToMany(mappedBy = "lot")
    private List<Stock> stocks = new ArrayList<>();

    public void modifier(String numero, LocalDate dluo, String origine) {
        this.numero = numero;
        this.dluo = dluo;
        this.origine = origine;
    }

    protected Lot() {}

    public Lot(Article article, String numero, LocalDate dluo, String origine) {
        this.article = article;
        this.numero = numero;
        this.dluo = dluo;
        this.origine = origine;
        article.ajouterLot(this);
    }

    public Article getArticle() {
        return article;
    }

    public String getNumero() {
        return numero;
    }

    public LocalDate getDluo() {
        return dluo;
    }

    public String getOrigine() {
        return origine;
    }
}
