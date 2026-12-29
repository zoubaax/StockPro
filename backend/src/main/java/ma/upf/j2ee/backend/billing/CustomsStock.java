package ma.upf.j2ee.backend.billing;

import jakarta.enterprise.context.Dependent;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.util.List;
import java.util.UUID;
import ma.upf.j2ee.backend.catalog.CatalogException;
import ma.upf.j2ee.backend.orders.StockAvailable;

@Dependent
public class CustomsStock {
    @PersistenceContext private EntityManager em;
    @Inject private StockAvailable available;

    public record Option(long id, long clientId, String lot, String location, int quantity) {}

    List<Option> options(long client) {
        List<?> rows = em.createNativeQuery("""
            select s.id, a.client_id, l.numero, e.code, s.quantite
            from stock s join lot l on l.id=s.lot_id join article a on a.id=l.article_id
            join emplacement e on e.id=s.emplacement_id
            where a.client_id=:client and s.quantite>0 and s.reservee=0 and e.type_emplacement='SOUS_DOUANE'
              and not e.bloque and not exists (select 1 from customs_hold h where h.stock_id=s.id and h.released_at is null)
            """).setParameter("client", client).getResultList();
        return rows.stream().map(value -> (Object[]) value).map(row -> new Option((Long) row[0], (Long) row[1],
                    (String) row[2], (String) row[3], (Integer) row[4])).toList();
    }

    public record Link(UUID caseId, String lot, String location, String destination) {}

    List<Link> links() {
        List<?> rows = em.createNativeQuery("""
            select h.case_id,l.numero,e.code,d.code from customs_hold h join stock s on s.id=h.stock_id
            join lot l on l.id=s.lot_id join emplacement e on e.id=s.emplacement_id
            left join emplacement d on d.id=h.destination_id
            """).getResultList();
        return rows.stream().map(value -> (Object[]) value).map(row -> new Link((UUID) row[0],
                (String) row[1], (String) row[2], (String) row[3])).toList();
    }

    public record Destination(long id, String code) {}

    List<Destination> destinations(UUID id) {
        List<?> rows = em.createNativeQuery("""
            select e.id,e.code from customs_hold h join stock s on s.id=h.stock_id
            join emplacement src on src.id=s.emplacement_id join allee a on a.id=src.allee_id
            join zone z on z.id=a.zone_id join zone w on w.entrepot_id=z.entrepot_id
            join allee b on b.zone_id=w.id join emplacement e on e.allee_id=b.id
            where h.case_id=:id and h.released_at is null and e.type_emplacement='RESERVE'
              and not e.bloque and not exists (select 1 from stock where emplacement_id=e.id and quantite>0)
            order by e.code
            """).setParameter("id", id).getResultList();
        return rows.stream().map(value -> (Object[]) value).map(row -> new Destination((Long) row[0], (String) row[1])).toList();
    }

    void link(UUID id, long client, long stock) {
        var rows = em.createNativeQuery("""
            select s.version from stock s join lot l on l.id=s.lot_id join article a on a.id=l.article_id
            join emplacement e on e.id=s.emplacement_id
            where s.id=:stock and a.client_id=:client and s.quantite>0 and s.reservee=0
              and e.type_emplacement='SOUS_DOUANE' and not e.bloque for update of s
            """).setParameter("stock", stock).setParameter("client", client).getResultList();
        if (rows.isEmpty()) throw new CatalogException(409, "Select stock held in customs for this client.");
        int inserted = em.createNativeQuery("""
            insert into customs_hold(case_id,stock_id,stock_version) values(:id,:stock,:version)
            on conflict do nothing
            """).setParameter("id", id).setParameter("stock", stock).setParameter("version", rows.get(0)).executeUpdate();
        if (inserted == 0 && em.createNativeQuery("select case_id from customs_hold where case_id=:id and stock_id=:stock")
                .setParameter("id", id).setParameter("stock", stock).getResultList().isEmpty())
            throw new CatalogException(409, "This stock already has a customs case.");
    }

    void release(UUID id, long client, long target, String actor) {
        var rows = em.createNativeQuery("""
            select s.id,s.lot_id,s.emplacement_id,s.quantite,z.entrepot_id
            from customs_hold h join stock s on s.id=h.stock_id join lot l on l.id=s.lot_id
            join article a on a.id=l.article_id join emplacement e on e.id=s.emplacement_id
            join allee b on b.id=e.allee_id join zone z on z.id=b.zone_id
            where h.case_id=:id and h.released_at is null and s.version=h.stock_version
              and s.quantite>0 and s.reservee=0 and a.client_id=:client and e.type_emplacement='SOUS_DOUANE'
              and not e.bloque and a.archive_le is null for update of h,s
            """).setParameter("id", id).setParameter("client", client).getResultList();
        if (rows.isEmpty()) throw new CatalogException(409, "Stock changed or already released.");
        Object[] row = (Object[]) rows.get(0);
        var destination = em.createNativeQuery("""
            select e.id from emplacement e join allee b on b.id=e.allee_id join zone z on z.id=b.zone_id
            where e.id=:target and z.entrepot_id=:warehouse and e.type_emplacement='RESERVE' and not e.bloque
            for update of e
            """).setParameter("target", target).setParameter("warehouse", row[4]).getResultList();
        if (destination.isEmpty()) throw new CatalogException(409, "Choose a reserve location in the same warehouse.");
        int moved = em.createNativeQuery("""
            insert into stock(lot_id,emplacement_id,quantite,reservee,version)
            select l.id,e.id,:qty,0,0 from lot l join article a on a.id=l.article_id cross join emplacement e
            where l.id=:lot and e.id=:target and e.capacite_g >= cast(a.poids_g as numeric)*:qty
              and e.capacite_mm3 >= cast(a.longueur_mm as numeric)*a.largeur_mm*a.hauteur_mm*:qty
              and not exists (select 1 from stock where emplacement_id=e.id and quantite>0)
            on conflict(lot_id,emplacement_id) do update set quantite=excluded.quantite,version=stock.version+1
            """).setParameter("lot", row[1]).setParameter("target", target).setParameter("qty", row[3]).executeUpdate();
        if (moved != 1) throw new CatalogException(409, "An empty reserve location with enough capacity is required.");
        em.createNativeQuery("update stock set quantite=0,version=version+1 where id=:id").setParameter("id", row[0]).executeUpdate();
        em.createNativeQuery("""
            insert into mouvement_stock(lot_id,type_mouvement,source_id,destination_id,quantite,auteur_sub)
            values(:lot,'TRANSFERT',:source,:target,:qty,:actor)
            """).setParameter("lot", row[1]).setParameter("source", row[2]).setParameter("target", target)
            .setParameter("qty", row[3]).setParameter("actor", actor).executeUpdate();
        em.createNativeQuery("update customs_hold set released_at=now(),destination_id=:target where case_id=:id")
                .setParameter("id", id).setParameter("target", target).executeUpdate();
        available.publish(client, ((Number) row[4]).longValue());
    }
}
