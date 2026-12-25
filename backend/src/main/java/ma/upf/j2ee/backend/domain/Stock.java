package ma.upf.j2ee.backend.domain;

import jakarta.persistence.*;
import jakarta.validation.constraints.*;

@Entity
@Table(name = "stock", uniqueConstraints = @UniqueConstraint(columnNames = {"lot_id", "emplacement_id"}))
public class Stock extends EntiteVersionnee {
    @NotNull
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "lot_id", nullable = false)
    private Lot lot;

    @NotNull
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "emplacement_id", nullable = false)
    private Emplacement emplacement;

    @PositiveOrZero
    @Column(name = "quantite", nullable = false)
    private int quantite;

    @PositiveOrZero
    @Column(name = "reservee", nullable = false)
    private int reservee;

    protected Stock() {}

    public Stock(Lot lot, Emplacement emplacement, int quantite) {
        this.lot = lot;
        this.emplacement = emplacement;
        this.quantite = quantite;
    }

    public Lot getLot() {
        return lot;
    }

    public Emplacement getEmplacement() {
        return emplacement;
    }

    public int getQuantite() {
        return quantite;
    }

    public int getReservee() {
        return reservee;
    }

    @Transient
    public int getDisponible() {
        return quantite - reservee;
    }

    public void recevoir(int nombre) {
        if (nombre <= 0) throw new IllegalArgumentException("Quantité non positive");
        quantite = Math.addExact(quantite, nombre);
    }

    public void reserver(int nombre) {
        if (nombre <= 0 || nombre > getDisponible()) {
            throw new IllegalArgumentException("Quantité indisponible");
        }
        reservee += nombre;
    }

    public void prelever(int nombre) {
        liberer(nombre);
        quantite -= nombre;
    }

    public void liberer(int nombre) {
        if (nombre <= 0 || nombre > reservee) {
            throw new IllegalArgumentException("Réservation insuffisante");
        }
        reservee -= nombre;
    }
}
