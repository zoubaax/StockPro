package ma.upf.j2ee.backend.domain;

import jakarta.persistence.*;
import jakarta.validation.constraints.*;

@Entity
@Table(name = "emplacement", uniqueConstraints = @UniqueConstraint(columnNames = {"allee_id", "code"}))
public class Emplacement extends EntiteVersionnee {
    @NotNull
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "allee_id", nullable = false)
    private Allee allee;

    @NotBlank
    @Size(max = 40)
    @Column(name = "code", nullable = false, length = 40)
    private String code;

    @NotNull
    @Enumerated(EnumType.STRING)
    @Column(name = "type_emplacement", nullable = false, length = 16)
    private TypeEmplacement typeEmplacement;

    @Positive
    @Column(name = "capacite_mm3", nullable = false)
    private long capaciteMm3;

    @Positive
    @Column(name = "capacite_g", nullable = false)
    private long capaciteG;

    @Column(name = "bloque", nullable = false)
    private boolean bloque;

    protected Emplacement() {}

    public Emplacement(Allee allee,
            String code,
            TypeEmplacement typeEmplacement,
            long capaciteMm3,
            long capaciteG) {
        this.allee = allee;
        this.code = code;
        this.typeEmplacement = typeEmplacement;
        this.capaciteMm3 = capaciteMm3;
        this.capaciteG = capaciteG;
        allee.ajouterEmplacement(this);
    }

    public Allee getAllee() {
        return allee;
    }

    public String getCode() {
        return code;
    }

    public TypeEmplacement getTypeEmplacement() {
        return typeEmplacement;
    }

    public long getCapaciteMm3() {
        return capaciteMm3;
    }

    public long getCapaciteG() {
        return capaciteG;
    }

    public boolean isBloque() {
        return bloque;
    }

    public void configurer(TypeEmplacement type, long volume, long poids) {
        typeEmplacement = type;
        capaciteMm3 = volume;
        capaciteG = poids;
    }

    public void bloquer() {
        bloque = true;
    }
}
