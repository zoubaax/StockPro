package ma.upf.j2ee.backend.domain;

import jakarta.persistence.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.Instant;
import java.util.List;
import java.util.ArrayList;

@Entity
@Table(name = "article", uniqueConstraints = @UniqueConstraint(columnNames = {"client_id", "reference"}))
@NamedQuery(name = "Article.parReference",
        query = "select a from Article a where a.client.id = :clientId and a.reference = :reference")
public class Article extends EntiteVersionnee {
    @NotNull
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "client_id", nullable = false)
    private Client client;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "famille_id")
    private FamilleArticle famille;

    @NotBlank
    @Size(max = 80)
    @Column(name = "reference", nullable = false, length = 80)
    private String reference;

    @NotBlank
    @Size(max = 200)
    @Column(name = "designation", nullable = false, length = 200)
    private String designation;

    @Valid
    @NotNull
    @Embedded
    private Dimensions dimensions;

    @Positive
    @Column(name = "poids_g", nullable = false)
    private long poidsG;

    @Size(max = 32)
    @Column(name = "classe_danger", length = 32)
    private String classeDanger;

    @Column(name = "archive_le")
    private Instant archiveLe;

    @Min(0)
    @Column(name = "seuil_reapprovisionnement", nullable = false)
    private int seuilReapprovisionnement;

    protected Article() {}

    public Article(Client client, FamilleArticle famille, String reference, String designation,
            Dimensions dimensions, long poidsG, String classeDanger) {
        this(client, famille, reference, designation, dimensions, poidsG, classeDanger, 0);
    }

    public Article(Client client,
            FamilleArticle famille,
            String reference,
            String designation,
            Dimensions dimensions,
            long poidsG,
            String classeDanger, int seuilReapprovisionnement) {
        this.client = client;
        this.famille = famille;
        modifier(reference, designation, dimensions, poidsG, classeDanger, seuilReapprovisionnement);
        client.ajouterArticle(this);
    }

    public void modifier(String reference, String designation, Dimensions dimensions, long poidsG, String classeDanger,
                         int seuilReapprovisionnement) {
        this.reference = reference;
        this.designation = designation;
        this.dimensions = dimensions;
        this.poidsG = poidsG;
        this.classeDanger = classeDanger;
        this.seuilReapprovisionnement = seuilReapprovisionnement;
    }

    public Client getClient() {
        return client;
    }

    public FamilleArticle getFamille() {
        return famille;
    }

    public String getReference() {
        return reference;
    }

    public String getDesignation() {
        return designation;
    }

    public Dimensions getDimensions() {
        return dimensions;
    }

    public long getPoidsG() {
        return poidsG;
    }

    public String getClasseDanger() {
        return classeDanger;
    }

    public Instant getArchiveLe() {
        return archiveLe;
    }

    public int getSeuilReapprovisionnement() { return seuilReapprovisionnement; }

    @OneToMany(mappedBy = "article")
    private List<Lot> lots = new ArrayList<>();

    public List<Lot> getLots() {
        return List.copyOf(lots);
    }

    public void archiver() {
        if (archiveLe == null) {
            archiveLe = Instant.now();
        }
    }

    void ajouterLot(Lot enfant) {
        lots.add(enfant);
    }
}
