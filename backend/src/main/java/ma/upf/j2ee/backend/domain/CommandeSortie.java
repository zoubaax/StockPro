package ma.upf.j2ee.backend.domain;

import jakarta.persistence.*;
import jakarta.validation.Valid;
import java.time.Instant;
import java.time.Duration;
import java.util.*;

@Entity
@Table(name = "commande_sortie")
public class CommandeSortie extends EntiteVersionnee {
    public enum Statut { EN_ATTENTE_RESERVATION, EN_LISTE_ATTENTE, RESERVEE, VALIDEE, EN_PREPARATION, PREPAREE, COLIS_BLOQUE, COLISEE, EXPEDIEE, ANNULEE }

    @Column(nullable = false, unique = true)
    private UUID demande;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    private Client client;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    private Entrepot entrepot;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    private Utilisateur utilisateur;
    @Column(name = "cree_le", nullable = false)
    private Instant creeLe;
    @Enumerated(EnumType.STRING)
    private Statut statut;
    @ManyToOne(fetch = FetchType.LAZY)
    private Vague vague;
    @Column(name = "attente_le")
    private Instant attenteLe;
    @Column(name = "reserve_le")
    private Instant reserveLe;
    private Instant expiration;
    @Column(name = "valide_le")
    private Instant valideLe;
    @Column(name = "annule_le")
    private Instant annuleLe;
    @Embedded @Valid
    private AdresseLivraison adresse;
    private String transporteur;

    @OneToMany(mappedBy = "commande", cascade = CascadeType.PERSIST)
    @OrderBy("id")
    private List<LigneCommande> lignes = new ArrayList<>();

    protected CommandeSortie() {}

    public CommandeSortie(UUID demande, Client client, Entrepot entrepot, Utilisateur utilisateur,
                          AdresseLivraison adresse, String transporteur) {
        if (!client.getId().equals(utilisateur.getClient().getId())) {
            throw new IllegalArgumentException("Order owner mismatch");
        }
        this.demande = demande;
        this.client = client;
        this.entrepot = entrepot;
        this.utilisateur = utilisateur;
        this.adresse = adresse;
        this.transporteur = transporteur;
        creeLe = Instant.now();
        statut = Statut.EN_ATTENTE_RESERVATION;
    }

    public void ajouter(Article article, int quantite) {
        if (!client.getId().equals(article.getClient().getId()) || article.getArchiveLe() != null || quantite < 1) {
            throw new IllegalArgumentException("Invalid order line");
        }
        lignes.add(new LigneCommande(this, article, quantite));
    }

    public void rejoindreListe(Instant maintenant) {
        if (statut != Statut.EN_ATTENTE_RESERVATION) throw new IllegalStateException();
        attenteLe = Objects.requireNonNull(maintenant);
        statut = Statut.EN_LISTE_ATTENTE;
    }

    public void reserver(Instant maintenant) {
        if (statut != Statut.EN_ATTENTE_RESERVATION && statut != Statut.EN_LISTE_ATTENTE) throw new IllegalStateException();
        reserveLe = maintenant;
        expiration = maintenant.plus(Duration.ofHours(statut == Statut.EN_LISTE_ATTENTE ? 4 : 24));
        statut = Statut.RESERVEE;
    }

    public void valider(Instant maintenant) {
        if (statut != Statut.RESERVEE || !maintenant.isBefore(expiration)) throw new IllegalStateException();
        valideLe = maintenant;
        statut = Statut.VALIDEE;
    }

    public void annuler(Instant maintenant) {
        if (statut != Statut.RESERVEE && statut != Statut.EN_LISTE_ATTENTE) throw new IllegalStateException();
        annuleLe = maintenant;
        statut = Statut.ANNULEE;
    }

    public void affecter(Vague vague) {
        if (statut != Statut.VALIDEE || !entrepot.getId().equals(vague.getEntrepot().getId())) {
            throw new IllegalStateException();
        }
        this.vague = vague;
        statut = Statut.EN_PREPARATION;
    }

    public void preparer() {
        if (statut != Statut.EN_PREPARATION) throw new IllegalStateException();
        statut = Statut.PREPAREE;
    }

    public void controlerColis(boolean blocked) {
        if (statut != Statut.PREPAREE && statut != Statut.COLIS_BLOQUE) throw new IllegalStateException();
        statut = blocked ? Statut.COLIS_BLOQUE : Statut.COLISEE;
    }

    public void expedier() {
        if (statut != Statut.COLISEE) throw new IllegalStateException();
        statut = Statut.EXPEDIEE;
    }

    public Vague getVague() { return vague; }
    public Instant getAttenteLe() { return attenteLe; }
    public Instant getExpiration() { return expiration; }
    public Client getClient() { return client; }
    public Entrepot getEntrepot() { return entrepot; }
    public Instant getCreeLe() { return creeLe; }
    public Statut getStatut() { return statut; }
    public AdresseLivraison getAdresse() { return adresse; }
    public String getTransporteur() { return transporteur; }
    public List<LigneCommande> getLignes() { return List.copyOf(lignes); }
}
