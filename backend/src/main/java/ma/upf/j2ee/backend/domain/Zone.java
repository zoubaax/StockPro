package ma.upf.j2ee.backend.domain;

import jakarta.persistence.*;
import jakarta.validation.constraints.*;
import java.util.List;
import java.util.ArrayList;

@Entity
@Table(name = "zone", uniqueConstraints = @UniqueConstraint(columnNames = {"entrepot_id", "code"}))
public class Zone extends EntiteVersionnee {
    @NotNull
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "entrepot_id", nullable = false)
    private Entrepot entrepot;

    @NotBlank
    @Size(max = 40)
    @Column(name = "code", nullable = false, length = 40)
    private String code;

    protected Zone() {}

    public Zone(Entrepot entrepot, String code) {
        this.entrepot = entrepot;
        this.code = code;
        entrepot.ajouterZone(this);
    }

    public Entrepot getEntrepot() {
        return entrepot;
    }

    public String getCode() {
        return code;
    }

    @OneToMany(mappedBy = "zone")
    private List<Allee> allees = new ArrayList<>();

    public List<Allee> getAllees() {
        return List.copyOf(allees);
    }

    void ajouterAllee(Allee enfant) {
        allees.add(enfant);
    }
}
