package ma.upf.j2ee.backend.domain;

import jakarta.persistence.*;
import jakarta.validation.constraints.*;
import java.util.List;
import java.util.ArrayList;

@Entity
@Table(name = "entrepot")
public class Entrepot extends EntiteVersionnee {
    @NotBlank
    @Size(max = 40)
    @Column(name = "code", nullable = false, unique = true, length = 40)
    private String code;

    @NotBlank
    @Size(max = 120)
    @Column(name = "nom", nullable = false, length = 120)
    private String nom;

    protected Entrepot() {}

    public Entrepot(String code, String nom) {
        this.code = code;
        this.nom = nom;
    }

    public String getCode() {
        return code;
    }

    public String getNom() {
        return nom;
    }

    public void renommer(String nom) { this.nom = nom; }

    @OneToMany(mappedBy = "entrepot")
    private List<Zone> zones = new ArrayList<>();

    public List<Zone> getZones() {
        return List.copyOf(zones);
    }

    void ajouterZone(Zone enfant) {
        zones.add(enfant);
    }
}
