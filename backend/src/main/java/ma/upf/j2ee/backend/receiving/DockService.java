package ma.upf.j2ee.backend.receiving;

import jakarta.annotation.security.RolesAllowed;
import jakarta.ejb.*;
import jakarta.interceptor.Interceptors;
import ma.upf.j2ee.backend.audit.AuditInterceptor;
import jakarta.persistence.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import ma.upf.j2ee.backend.catalog.CatalogException;
import ma.upf.j2ee.backend.domain.*;
import ma.upf.j2ee.backend.security.*;

import java.time.*;
import java.time.format.*;
import static ma.upf.j2ee.backend.receiving.Receiving.Booking;

@Stateless
@Interceptors(AuditInterceptor.class)
@RolesAllowed({"ADMIN", "CHEF_ENTREPOT"})
public class DockService {
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm")
            .withResolverStyle(ResolverStyle.STRICT);
    @PersistenceContext private EntityManager em;
    @EJB private AccessService access;

    private Reception editable(long id, Long version) {
        var user = access.current();
        var receipt = em.find(Reception.class, id, LockModeType.PESSIMISTIC_WRITE);
        if (receipt == null || (!user.roles().contains("ADMIN")
                && !user.warehouseIds().contains(receipt.getEntrepot().getId()))) throw new AccessDenied();
        if (receipt.getControleLe() != null || version == null || version != receipt.getVersion()) {
            throw new CatalogException(409, "Receipt changed or completed. Refresh the schedule.");
        }
        return receipt;
    }

    public void book(long id, @NotNull @Valid Booking input) {
        var receipt = editable(id, input.version());
        DockSlot slot;
        try {
            slot = new DockSlot(input.dock(), input.day(), LocalTime.parse(input.from(), TIME),
                    LocalTime.parse(input.to(), TIME), input.carrier(), input.email());
        } catch (DateTimeException | IllegalArgumentException invalid) {
            throw new CatalogException(400, "Choose valid start and end times on the same day.");
        }
        // Lock the warehouse even for its first appointment, when there are no slot rows to lock.
        em.lock(receipt.getEntrepot(), LockModeType.PESSIMISTIC_WRITE);
        if (!slot.start().isAfter(Instant.now())) throw new CatalogException(400, "Choose a future time.");
        var conflict = em.createQuery("""
                select r.id from Reception r where r.entrepot = :site and r.id <> :id
                and r.controleLe is null and r.slot.dock = :dock
                and r.slot.start < :finish and r.slot.end > :begin
                """, Long.class).setParameter("site", receipt.getEntrepot()).setParameter("id", id)
                .setParameter("dock", slot.dock()).setParameter("finish", slot.end())
                .setParameter("begin", slot.start()).setMaxResults(1).getResultList();
        if (!conflict.isEmpty()) throw new CatalogException(409, "Dock already booked. Choose another time or dock.");
        var old = receipt.getSlot();
        if (old != null && old.dock().equals(slot.dock()) && old.start().equals(slot.start())
                && old.end().equals(slot.end()) && old.email().equals(slot.email())
                && old.carrier().equals(slot.carrier())) return;
        receipt.schedule(slot);
    }

    public void clear(long id, Long version) {
        var receipt = editable(id, version);
        if (receipt.getSlot() == null) throw new CatalogException(409, "No appointment to remove.");
        receipt.schedule(null);
    }
}
