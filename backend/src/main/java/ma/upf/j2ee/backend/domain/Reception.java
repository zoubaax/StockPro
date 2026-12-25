package ma.upf.j2ee.backend.domain;

import jakarta.persistence.*;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "reception")
public class Reception extends EntiteVersionnee {
    @Column(nullable = false, length = 80)
    private String reference;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    private Entrepot entrepot;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    private Client client;
    @ManyToOne(fetch = FetchType.LAZY)
    private Utilisateur operateur;
    @Column(name = "arrivee_prevue", nullable = false)
    private LocalDate arriveePrevue;
    @Column(name = "annonce_le", nullable = false)
    private Instant annonceLe;
    @Column(name = "annonce_par", nullable = false)
    private String annoncePar;
    @Column(name = "controle_le")
    private Instant controleLe;
    @Column(name = "controle_par")
    private String controlePar;
    @Embedded
    private DockSlot slot;

    @OneToMany(mappedBy = "reception", cascade = CascadeType.PERSIST)
    @OrderBy("id")
    private List<LigneReception> lignes = new ArrayList<>();

    protected Reception() {}

    public Reception(String reference, Entrepot entrepot, Client client, Utilisateur operateur,
                     LocalDate arriveePrevue, String auteur) {
        this.reference = reference;
        this.entrepot = entrepot;
        this.client = client;
        this.operateur = operateur;
        this.arriveePrevue = arriveePrevue;
        this.annoncePar = auteur;
        this.annonceLe = Instant.now();
    }

    public void ajouter(Lot lot, int quantite, TypeEmplacement stockage) {
        if (controleLe != null || !client.getId().equals(lot.getArticle().getClient().getId())) {
            throw new IllegalStateException("Lot incompatible");
        }
        lignes.add(new LigneReception(this, lot, quantite, stockage));
    }

    public void terminer(String auteur) {
        if (controleLe != null || lignes.isEmpty() || lignes.stream().anyMatch(l -> l.getRecue() == null)) {
            throw new IllegalStateException("Contrôle incomplet ou déjà validé");
        }
        controlePar = auteur;
        controleLe = Instant.now();
    }

    public DockSlot getSlot() { return slot; }

    public void schedule(DockSlot slot) {
        if (controleLe != null) throw new IllegalStateException();
        this.slot = slot;
        if (slot != null) arriveePrevue = slot.day();
    }

    public String getReference() { return reference; }
    public Entrepot getEntrepot() { return entrepot; }
    public Client getClient() { return client; }
    public Utilisateur getOperateur() { return operateur; }
    public LocalDate getArriveePrevue() { return arriveePrevue; }
    public Instant getControleLe() { return controleLe; }
    public List<LigneReception> getLignes() { return List.copyOf(lignes); }
}
