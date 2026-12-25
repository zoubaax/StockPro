package ma.upf.j2ee.backend.catalog;

import jakarta.ejb.ApplicationException;

@ApplicationException(rollback = true)
public class CatalogException extends RuntimeException {
    private final int status;

    public CatalogException(int status, String message) {
        super(message);
        this.status = status;
    }

    public int status() {
        return status;
    }

    static void require(boolean condition, String message) {
        if (!condition) throw new CatalogException(400, message);
    }

    static void checkVersion(long actual, Long expected) {
        if (expected == null || actual != expected) {
            throw new CatalogException(409, "Record changed. Refresh before editing.");
        }
    }
}
