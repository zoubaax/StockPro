package ma.upf.j2ee.backend.domain;

import jakarta.persistence.*;
import jakarta.validation.constraints.*;
import java.util.List;
import java.util.ArrayList;

@Entity
@Table(name = "client")
public class Client extends EntiteVersionnee {
    @NotBlank
    @Size(max = 40)
    @Column(name = "code", nullable = false, unique = true, length = 40)
    private String code;

    @NotBlank
    @Size(max = 160)
    @Column(name = "raison_sociale", nullable = false, length = 160)
    private String raisonSociale;

    protected Client() {}

    public Client(String code, String raisonSociale) {
        this.code = code;
        this.raisonSociale = raisonSociale;
    }

    public String getCode() {
        return code;
    }

    public String getRaisonSociale() {
        return raisonSociale;
    }

    public void modifier(String code, String raisonSociale) {
        this.code = code;
        this.raisonSociale = raisonSociale;
    }

    @OneToMany(mappedBy = "client")
    private List<Article> articles = new ArrayList<>();

    public List<Article> getArticles() {
        return List.copyOf(articles);
    }

    @OneToOne(mappedBy = "client", fetch = FetchType.LAZY)
    private ContratClient contrat;

    public ContratClient getContrat() {
        return contrat;
    }

    public ContratClient souscrire(int maxEmplacements) {
        if (contrat != null) {
            throw new IllegalStateException("Contrat déjà défini");
        }
        contrat = new ContratClient(this, maxEmplacements);
        return contrat;
    }

    void ajouterArticle(Article enfant) {
        articles.add(enfant);
    }
}
