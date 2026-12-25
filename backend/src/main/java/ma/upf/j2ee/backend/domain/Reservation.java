package ma.upf.j2ee.backend.domain;

import jakarta.persistence.*;

@Entity
@Table(name = "reservation", uniqueConstraints = @UniqueConstraint(columnNames = {"ligne_id", "stock_id"}))
public class Reservation extends Entite {
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    private LigneCommande ligne;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    private Stock stock;
    private int quantite;
    @OneToOne(fetch = FetchType.LAZY)
    private Sortie sortie;

    protected Reservation() {}

    public Reservation(LigneCommande ligne, Stock stock, int quantite) {
        if (!ligne.getArticle().getId().equals(stock.getLot().getArticle().getId())) {
            throw new IllegalArgumentException("Stock does not match the requested article");
        }
        stock.reserver(quantite);
        this.ligne = ligne;
        this.stock = stock;
        this.quantite = quantite;
    }

    public LigneCommande getLigne() { return ligne; }
    public Stock getStock() { return stock; }
    public int getQuantite() { return quantite; }
    public boolean isPicked() { return sortie != null; }

    public Sortie prelever(String auteur) {
        if (sortie != null) throw new IllegalStateException();
        stock.prelever(quantite);
        sortie = new Sortie(stock.getLot(), stock.getEmplacement(), quantite, auteur);
        return sortie;
    }

    public void liberer() {
        if (sortie != null) throw new IllegalStateException();
        stock.liberer(quantite);
    }
}
