package ma.upf.j2ee.backend.domain;

import jakarta.persistence.*;

@Entity
@Table(name = "ligne_commande")
public class LigneCommande extends Entite {
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    private CommandeSortie commande;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    private Article article;
    private int quantite;
    private String reference;
    private String designation;

    protected LigneCommande() {}

    LigneCommande(CommandeSortie commande, Article article, int quantite) {
        this.commande = commande;
        this.article = article;
        this.quantite = quantite;
        reference = article.getReference();
        designation = article.getDesignation();
    }

    public CommandeSortie getCommande() { return commande; }
    public Article getArticle() { return article; }
    public int getQuantite() { return quantite; }
    public String getReference() { return reference; }
    public String getDesignation() { return designation; }
}
