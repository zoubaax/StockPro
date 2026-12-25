package ma.upf.j2ee.backend.domain;

import jakarta.persistence.MappedSuperclass;
import jakarta.persistence.Version;

@MappedSuperclass
public abstract class EntiteVersionnee extends Entite {
    @Version
    private long version;

    public long getVersion() {
        return version;
    }
}
