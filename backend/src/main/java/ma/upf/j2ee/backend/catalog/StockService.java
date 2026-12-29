package ma.upf.j2ee.backend.catalog;

import jakarta.annotation.security.RolesAllowed;
import jakarta.ejb.*;
import jakarta.interceptor.Interceptors;
import ma.upf.j2ee.backend.audit.AuditInterceptor;
import jakarta.persistence.*;
import jakarta.persistence.criteria.*;
import ma.upf.j2ee.backend.domain.*;
import ma.upf.j2ee.backend.security.*;
import java.util.*;

import static ma.upf.j2ee.backend.catalog.Catalog.*;
import static ma.upf.j2ee.backend.catalog.CatalogException.require;

@Stateless
@Interceptors(AuditInterceptor.class)
@RolesAllowed({"ADMIN", "CLIENT", "CHEF_ENTREPOT"})
public class StockService {
    @PersistenceContext
    private EntityManager em;
    @EJB
    private AccessService access;

    public Page<Row> search(Filter filter) {
        require(filter.page() >= 0 && filter.page() <= 1_000_000 && filter.size() > 0 && filter.size() <= 100,
                "Invalid page or page size.");
        require(filter.quantity() == null || filter.quantity() >= 0, "Quantity must be nonnegative.");
        var caller = access.current();
        var cb = em.getCriteriaBuilder();
        var query = cb.createTupleQuery();
        var article = query.from(Article.class);
        Join<Article, Lot> lot = article.join("lots", JoinType.LEFT);
        Join<Lot, Stock> stock = lot.join("stocks", JoinType.LEFT);
        Join<Stock, Emplacement> location = stock.join("emplacement", JoinType.LEFT);
        article.fetch("client");
        List<Predicate> where = new ArrayList<>();
        if (!caller.roles().contains("ADMIN")) {
            if (caller.roles().contains("CHEF_ENTREPOT")) {
                if (caller.warehouseIds().isEmpty()) return new Page<>(List.of(), false);
                where.add(location.get("allee").get("zone").get("entrepot").get("id").in(caller.warehouseIds()));
            } else {
                if (caller.clientId() == null) throw new AccessDenied();
                access.requireClient(filter.client() == null ? caller.clientId() : filter.client());
                where.add(cb.equal(article.get("client").get("id"), caller.clientId()));
            }
        }
        where.add(filter.archived() ? article.get("archiveLe").isNotNull() : article.get("archiveLe").isNull());
        contains(cb, where, article.get("reference"), filter.reference());
        contains(cb, where, lot.get("numero"), filter.lot());
        contains(cb, where, location.get("code"), filter.location());
        if (filter.client() != null) where.add(cb.equal(article.get("client").get("id"), filter.client()));
        if (filter.expiry() != null) where.add(cb.equal(lot.get("dluo"), filter.expiry()));
        if (filter.quantity() != null) where.add(cb.equal(cb.coalesce(stock.<Integer>get("quantite"), 0), filter.quantity()));

        query.multiselect(article, lot, stock, location).where(where.toArray(Predicate[]::new))
                .orderBy(cb.asc(article.get("reference")), cb.asc(article.get("id")),
                        cb.asc(lot.get("id")), cb.asc(stock.get("id")));
        var rows = em.createQuery(query).setFirstResult(filter.page() * filter.size())
                .setMaxResults(filter.size() + 1).getResultList();
        return new Page<>(rows.stream().limit(filter.size()).map(this::row).toList(), rows.size() > filter.size());
    }

    private void contains(CriteriaBuilder cb, List<Predicate> where, Path<String> path, String text) {
        if (text != null && !text.isBlank()) {
            where.add(cb.gt(cb.locate(cb.lower(path), text.strip().toLowerCase(Locale.ROOT)), 0));
        }
    }

    private Row row(Tuple tuple) {
        var a = tuple.get(0, Article.class);
        var l = tuple.get(1, Lot.class);
        var s = tuple.get(2, Stock.class);
        var location = tuple.get(3, Emplacement.class);
        var d = a.getDimensions();
        return new Row(a.getId(), a.getClient().getId(), a.getClient().getRaisonSociale(), a.getReference(),
                a.getDesignation(), d.getLongueurMm(), d.getLargeurMm(), d.getHauteurMm(), a.getPoidsG(),
                a.getClasseDanger(), a.getVersion(), l == null ? null : l.getId(), l == null ? null : l.getNumero(),
                l == null ? null : l.getDluo(), l == null ? null : l.getOrigine(), l == null ? null : l.getVersion(),
                location == null ? null : location.getCode(), s == null ? 0 : s.getQuantite(),
                s == null ? 0 : s.getReservee(), a.getArchiveLe() != null, a.getSeuilReapprovisionnement(),
                location != null && location.getTypeEmplacement() == ma.upf.j2ee.backend.domain.TypeEmplacement.SOUS_DOUANE);
    }
}
