package ma.upf.j2ee.backend.domain;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "expedition")
public class Expedition {
    @Id @Column(name = "commande_id") private Long orderId;
    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "commande_id", insertable = false, updatable = false)
    private CommandeSortie commande;
    @Column(name = "transporteur", length = 120) private String carrier;
    @Column(name = "numero_suivi", length = 120) private String trackingNumber;
    @Column(name = "depart_le") private Instant departedAt;
    @Column(name = "confirme_par") private long confirmedBy;

    protected Expedition() {}

    public CommandeSortie getCommande() { return commande; }
    public String getCarrier() { return carrier; }
    public String getTrackingNumber() { return trackingNumber; }
    public Instant getDepartedAt() { return departedAt; }
}
