package ma.upf.j2ee.backend.domain;

import jakarta.persistence.*;

@Entity
@Table(name = "ligne_reception")
public class LigneReception extends Entite {
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    private Reception reception;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    private Lot lot;
    private int attendue;
    @Enumerated(EnumType.STRING)
    private TypeEmplacement stockage;
    private Integer recue;
    private Integer refusee;
    @Column(length = 500)
    private String motif;

    protected LigneReception() {}

    LigneReception(Reception reception, Lot lot, int attendue, TypeEmplacement stockage) {
        this.reception = reception;
        this.lot = lot;
        this.attendue = attendue;
        this.stockage = stockage;
    }

    public void controler(int recue, int refusee, String motif) {
        if (this.recue != null || refusee < 0 || refusee > recue) {
            throw new IllegalArgumentException("Contrôle invalide");
        }
        this.recue = recue;
        this.refusee = refusee;
        this.motif = motif;
    }

    public Lot getLot() { return lot; }
    public int getAttendue() { return attendue; }
    public TypeEmplacement getStockage() { return stockage; }
    public Integer getRecue() { return recue; }
    public Integer getRefusee() { return refusee; }
    public String getMotif() { return motif; }
}
