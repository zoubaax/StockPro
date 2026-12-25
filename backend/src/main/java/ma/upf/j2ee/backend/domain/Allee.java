package ma.upf.j2ee.backend.domain;

import jakarta.persistence.*;
import jakarta.validation.constraints.*;
import java.util.List;
import java.util.ArrayList;

@Entity
@Table(name = "allee", uniqueConstraints = @UniqueConstraint(columnNames = {"zone_id", "code"}))
public class Allee extends EntiteVersionnee {
    @NotNull
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "zone_id", nullable = false)
    private Zone zone;

    @NotBlank
    @Size(max = 40)
    @Column(name = "code", nullable = false, length = 40)
    private String code;

    protected Allee() {}

    public Allee(Zone zone, String code) {
        this.zone = zone;
        this.code = code;
        zone.ajouterAllee(this);
    }

    public Zone getZone() {
        return zone;
    }

    public String getCode() {
        return code;
    }

    @OneToMany(mappedBy = "allee")
    private List<Emplacement> emplacements = new ArrayList<>();

    public List<Emplacement> getEmplacements() {
        return List.copyOf(emplacements);
    }

    void ajouterEmplacement(Emplacement enfant) {
        emplacements.add(enfant);
    }
}
