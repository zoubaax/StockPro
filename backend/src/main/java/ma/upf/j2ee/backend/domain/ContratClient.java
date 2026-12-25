package ma.upf.j2ee.backend.domain;

import jakarta.persistence.*;
import jakarta.validation.constraints.Positive;

@Entity
@Table(name = "contrat_client")
public class ContratClient {
    @Id
    @Column(name = "client_id")
    private Long id;

    @MapsId
    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "client_id")
    private Client client;

    @Positive
    @Column(name = "max_emplacements", nullable = false)
    private int maxEmplacements;

    @Version
    private long version;

    protected ContratClient() {}

    ContratClient(Client client, int maxEmplacements) {
        this.client = client;
        this.maxEmplacements = maxEmplacements;
    }

    public Long getId() {
        return id;
    }

    public Client getClient() {
        return client;
    }

    public int getMaxEmplacements() {
        return maxEmplacements;
    }

    public long getVersion() {
        return version;
    }
}
