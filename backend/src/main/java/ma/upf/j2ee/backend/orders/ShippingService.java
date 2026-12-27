package ma.upf.j2ee.backend.orders;

import jakarta.annotation.security.RolesAllowed;
import jakarta.ejb.*;
import jakarta.interceptor.Interceptors;
import ma.upf.j2ee.backend.audit.AuditInterceptor;
import jakarta.persistence.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import ma.upf.j2ee.backend.catalog.Catalog.Page;
import ma.upf.j2ee.backend.catalog.CatalogException;
import ma.upf.j2ee.backend.domain.*;
import ma.upf.j2ee.backend.security.*;

import java.util.*;
import static ma.upf.j2ee.backend.domain.CommandeSortie.Statut.COLISEE;

@Stateless
@Interceptors(AuditInterceptor.class)
@RolesAllowed("CHEF_ENTREPOT")
public class ShippingService {
    @PersistenceContext private EntityManager em;
    @EJB private AccessService access;

    public record Departure(@NotBlank @Size(max=120) String carrier,
                            @NotBlank @Size(max=120) String trackingNumber) {}
    public record Parcel(long id, long grams) {}
    public record Delivery(long orderId, String warehouse, AdresseLivraison address,
                           String requestedCarrier, List<Parcel> parcels, Orders.Tracking shipment) {}

    private void checkPage(int page) {
        if (page < 0 || page > 1_000_000) throw new CatalogException(400, "Invalid page.");
    }

    public Page<Delivery> ready(int page) {
        checkPage(page);
        var sites = access.current().warehouseIds();
        if (sites.isEmpty()) return new Page<>(List.of(), false);
        var rows = em.createQuery("""
                select c from CommandeSortie c join fetch c.entrepot
                where c.entrepot.id in :sites and c.statut=:packed order by c.id desc
                """, CommandeSortie.class).setParameter("sites", sites).setParameter("packed", COLISEE)
                .setFirstResult(page * 10).setMaxResults(11).getResultList();
        return new Page<>(rows.stream().limit(10).map(o -> view(o, null)).toList(), rows.size() > 10);
    }

    @RolesAllowed({"CHEF_ENTREPOT", "CLIENT"})
    public Page<Delivery> history(int page, String search) {
        checkPage(page);
        if (search.length() > 120) throw new CatalogException(400, "Search text is too long.");
        var user = access.current();
        boolean manager = user.roles().contains("CHEF_ENTREPOT");
        if (manager && user.warehouseIds().isEmpty()) return new Page<>(List.of(), false);
        if (!manager && user.clientId() == null) throw new AccessDenied();
        var graph = em.createEntityGraph(Expedition.class);
        graph.addSubgraph("commande").addAttributeNodes("entrepot");
        var query = em.createQuery("""
                select x from Expedition x join x.commande c
                where (locate(lower(:q),lower(x.trackingNumber)) > 0 or locate(lower(:q),lower(x.carrier)) > 0)
                """ + (manager ? " and c.entrepot.id in :sites" : " and c.client.id=:client")
                + " order by x.departedAt desc, x.orderId desc", Expedition.class);
        if (manager) query.setParameter("sites", user.warehouseIds());
        else query.setParameter("client", user.clientId());
        var rows = query.setParameter("q", search.strip()).setHint("jakarta.persistence.fetchgraph", graph)
                .setFirstResult(page * 10)
                .setMaxResults(11).getResultList();
        return new Page<>(rows.stream().limit(10).map(x -> view(x.getCommande(), x)).toList(), rows.size() > 10);
    }

    private Delivery view(CommandeSortie order, Expedition shipment) {
        var parcels = em.createQuery("select p.id, p.measured from Colis p where p.commande=:order order by p.id",
                Object[].class).setParameter("order", order).getResultStream()
                .map(row -> new Parcel((Long) row[0], (Long) row[1])).toList();
        return new Delivery(order.getId(), order.getEntrepot().getNom(), order.getAdresse(),
                order.getTransporteur(), parcels, shipment == null ? null : Orders.Tracking.from(shipment));
    }

    @RolesAllowed({"CHEF_ENTREPOT", "CLIENT"})
    public ShippingPdf.Manifest document(long id, boolean labels) {
        var user = access.current();
        var order = em.find(CommandeSortie.class, id);
        if (order == null) throw new AccessDenied();
        boolean shipped = order.getStatut() == CommandeSortie.Statut.EXPEDIEE;
        if (user.roles().contains("CHEF_ENTREPOT")) {
            if (!user.warehouseIds().contains(order.getEntrepot().getId())) throw new AccessDenied();
        } else if (labels || !shipped || !order.getClient().getId().equals(user.clientId())) {
            throw new AccessDenied();
        }
        if (!shipped && order.getStatut() != COLISEE) {
            throw new CatalogException(409, "Finish the packing checks before printing.");
        }
        var delivery = view(order, shipped ? em.find(Expedition.class, id) : null);
        if (delivery.parcels().isEmpty()) throw new CatalogException(409, "No parcels to print.");
        var items = order.getLignes().stream().map(l -> new ShippingPdf.Item(
                l.getReference(), l.getDesignation(), l.getQuantite())).toList();
        return new ShippingPdf.Manifest(delivery, order.getClient().getRaisonSociale(), items);
    }

    public Delivery depart(long id, @NotNull @Valid Departure input) {
        var user = access.current();
        var order = em.find(CommandeSortie.class, id, LockModeType.PESSIMISTIC_WRITE);
        if (order == null || !user.warehouseIds().contains(order.getEntrepot().getId())) throw new AccessDenied();
        if (order.getStatut() != COLISEE) throw new CatalogException(409, "Only packed orders can depart. Refresh the list.");
        var boxes = em.createQuery("select p from Colis p where p.commande=:order", Colis.class)
                .setParameter("order", order).getResultList();
        if (boxes.isEmpty() || boxes.stream().anyMatch(Colis::blocked)) {
            throw new CatalogException(409, "Every parcel must pass packing checks before departure.");
        }
        // Protect the tracking key across concurrent departures of different orders.
        int saved = em.createNativeQuery("""
                insert into expedition(commande_id, transporteur, numero_suivi, confirme_par)
                values (:id, :carrier, :tracking, :actor) on conflict do nothing
                """).setParameter("id", id).setParameter("carrier", clean(input.carrier()))
                .setParameter("tracking", clean(input.trackingNumber())).setParameter("actor", user.id())
                .executeUpdate();
        if (saved != 1) throw new CatalogException(409, "This carrier and tracking number are already registered.");
        order.expedier();
        return view(order, em.find(Expedition.class, id));
    }

    private static String clean(String value) {
        if (value.isBlank() || value.chars().anyMatch(Character::isISOControl)) {
            throw new CatalogException(400, "Enter a carrier and a tracking number on single lines.");
        }
        return value.strip().replaceAll(" +", " ");
    }
}
