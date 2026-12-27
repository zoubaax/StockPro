package ma.upf.j2ee.backend.domain;

import jakarta.persistence.*;
import jakarta.validation.constraints.*;
import java.util.Set;
import java.util.HashSet;
import java.util.Collection;

@Entity
@Table(name = "utilisateur")
public class Utilisateur extends EntiteVersionnee {
    @NotBlank
    @Size(max = 255)
    @Column(name = "keycloak_sub", nullable = false, unique = true, length = 255)
    private String keycloakSub;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "client_id")
    private Client client;

    protected Utilisateur() {}

    public Utilisateur(String keycloakSub, Client client) {
        this.keycloakSub = keycloakSub;
        this.client = client;
    }

    public String getKeycloakSub() {
        return keycloakSub;
    }

    public Client getClient() {
        return client;
    }

    @ManyToMany
    @JoinTable(name = "affectation_entrepot",
            joinColumns = @JoinColumn(name = "utilisateur_id"),
            inverseJoinColumns = @JoinColumn(name = "entrepot_id"))
    private Set<Entrepot> entrepots = new HashSet<>();

    public Set<Entrepot> getEntrepots() {
        return Set.copyOf(entrepots);
    }

    public void affecter(Entrepot entrepot) {
        entrepots.add(entrepot);
    }

    public void configurer(Client client, Collection<Entrepot> entrepots) {
        this.client = client;
        this.entrepots.clear();
        this.entrepots.addAll(entrepots);
    }
}
