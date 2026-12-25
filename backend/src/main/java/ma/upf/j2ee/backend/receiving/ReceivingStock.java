package ma.upf.j2ee.backend.receiving;

import jakarta.enterprise.context.Dependent;
import jakarta.persistence.*;
import ma.upf.j2ee.backend.catalog.CatalogException;
import ma.upf.j2ee.backend.domain.*;
import ma.upf.j2ee.backend.security.AccessDenied;

import java.util.*;
import static ma.upf.j2ee.backend.receiving.PutawayPlanner.*;
import static ma.upf.j2ee.backend.receiving.Receiving.*;

@Dependent
class ReceivingStock {
    @PersistenceContext
    private EntityManager em;

    // Aggregate every owner's stock, including reserved units. Cast before multiplying.
    private static final String SPACE = """
        select e.id, concat(z.code,' / ',a.code,' / ',e.code), e.type_emplacement,
               e.capacite_mm3 - coalesce(sum(cast(p.longueur_mm as numeric)*p.largeur_mm*p.hauteur_mm*s.quantite),0),
               e.capacite_g - coalesce(sum(cast(p.poids_g as numeric)*s.quantite),0),
               coalesce(bool_or(p.client_id=:client and s.quantite>0),false)
        from emplacement e join allee a on e.allee_id=a.id join zone z on a.zone_id=z.id
        left join stock s on s.emplacement_id=e.id left join lot l on l.id=s.lot_id
        left join article p on p.id=l.article_id
        where z.entrepot_id=:warehouse and not e.bloque
        group by e.id, z.code, a.code
        """;

    void lockForPosting(Reception receipt, List<Placement> proposed) {
        // All receipts take locks in the same order. Article edits also lock the article row.
        var articles = receipt.getLignes().stream().map(l -> l.getLot().getArticle().getId()).distinct().sorted().toList();
        for (long id : articles) {
            em.refresh(em.find(Article.class, id), LockModeType.PESSIMISTIC_WRITE);
        }
        // A lot may have been loaded while waiting for an article edit to finish.
        receipt.getLignes().forEach(line -> em.refresh(line.getLot()));
        em.find(ContratClient.class, receipt.getClient().getId(), LockModeType.PESSIMISTIC_WRITE);
        if (proposed.isEmpty()) return;
        var ids = proposed.stream().map(Placement::locationId).distinct().toList();
        var locked = em.createNativeQuery("""
                select e.id from emplacement e join allee a on e.allee_id=a.id join zone z on z.id=a.zone_id
                where e.id in (:ids) and z.entrepot_id=:site order by e.id for update of e
                """).setParameter("ids", ids).setParameter("site", receipt.getEntrepot().getId()).getResultList();
        if (locked.size() != ids.size()) throw new AccessDenied();
    }

    List<Placement> propose(Reception receipt, List<Demand> demands) {
        if (demands.isEmpty()) return List.of();
        long client = receipt.getClient().getId();
        var contract = em.find(ContratClient.class, client);
        if (contract == null) throw new CatalogException(409, "A storage contract is required.");
        long used = em.createQuery("""
                select count(distinct s.emplacement.id) from Stock s
                where s.lot.article.client.id=:client and s.quantite>0
                """, Long.class).setParameter("client", client).getSingleResult();
        List<?> rows = em.createNativeQuery(SPACE).setParameter("client", client)
                .setParameter("warehouse", receipt.getEntrepot().getId()).getResultList();
        return plan(demands, rows.stream().map(row -> slot((Object[]) row)).toList(), contract.getMaxEmplacements() - used);
    }

    private Slot slot(Object[] row) {
        return new Slot(((Number) row[0]).longValue(), (String) row[1], TypeEmplacement.valueOf((String) row[2]),
                ((Number) row[3]).longValue(), ((Number) row[4]).longValue(), (boolean) row[5]);
    }

    void post(LigneReception line, Placement placement, String actor) {
        var location = em.find(Emplacement.class, placement.locationId());
        var stock = em.createQuery("select s from Stock s where s.lot=:lot and s.emplacement=:location", Stock.class)
                .setParameter("lot", line.getLot()).setParameter("location", location)
                .setLockMode(LockModeType.PESSIMISTIC_WRITE).getResultStream().findFirst().orElse(null);
        if (stock == null) {
            em.persist(new Stock(line.getLot(), location, placement.quantity()));
        } else {
            if (stock.getQuantite() > Integer.MAX_VALUE - placement.quantity()) {
                throw new CatalogException(409, "Stock unit limit reached.");
            }
            stock.recevoir(placement.quantity());
        }
        em.persist(new Entree(line, location, placement.quantity(), actor));
    }
}
