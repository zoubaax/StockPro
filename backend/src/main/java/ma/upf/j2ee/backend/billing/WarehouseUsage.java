package ma.upf.j2ee.backend.billing;

import jakarta.enterprise.context.Dependent;
import jakarta.json.Json;
import jakarta.json.JsonObject;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.time.YearMonth;

@Dependent
class WarehouseUsage {
    @PersistenceContext private EntityManager em;

    // Count a location once per UTC day if it held any stock for this client.
    private static final String USAGE = """
        with movements as (
            select a.client_id, x.location, m.valide_le, m.id, x.delta
            from mouvement_stock m join lot l on l.id=m.lot_id join article a on a.id=l.article_id
            cross join lateral (values (m.source_id,-m.quantite),(m.destination_id,m.quantite)) x(location,delta)
            where x.location is not null and m.valide_le < :endTime
        ), balances as (
            select client_id, location, valide_le,
                sum(delta) over(partition by client_id,location order by valide_le,id) as balance,
                lead(valide_le) over(partition by client_id,location order by valide_le,id) as next_time
            from movements
        ), occupied as (
            select distinct client_id,location,day
            from balances cross join generate_series(0,:days - 1) day
            where balance > 0 and valide_le < cast(:startTime as timestamptz) + (day+1)*interval '24 hours'
              and coalesce(next_time,:endTime) > cast(:startTime as timestamptz) + day*interval '24 hours'
              and (next_time is null or next_time > valide_le)
        ), usage_rows as (
            select client_id,count(*) as storage,0 as picking,0 as shipping from occupied group by client_id
            union all
            select o.client_id,0,count(distinct l.id),0
            from reservation r join ligne_commande l on l.id=r.ligne_id
            join commande_sortie o on o.id=l.commande_id join mouvement_stock m on m.id=r.sortie_id
            where m.valide_le >= :startTime and m.valide_le < :endTime group by o.client_id
            union all
            select o.client_id,0,0,count(*) from expedition e join commande_sortie o on o.id=e.commande_id
            where e.depart_le >= :startTime and e.depart_le < :endTime group by o.client_id
        )
        select client_id,sum(storage),sum(picking),sum(shipping) from usage_rows group by client_id
        """;

    JsonObject snapshot(YearMonth month) {
        var start = month.atDay(1).atStartOfDay(java.time.ZoneOffset.UTC).toInstant();
        var end = month.plusMonths(1).atDay(1).atStartOfDay(java.time.ZoneOffset.UTC).toInstant();
        var rows = em.createNativeQuery(USAGE).setParameter("startTime", start)
                .setParameter("endTime", end).setParameter("days", month.lengthOfMonth()).getResultList();
        var usage = Json.createArrayBuilder();
        for (Object value : rows) {
            Object[] row = (Object[]) value;
            usage.add(Json.createObjectBuilder().add("clientId", ((Number) row[0]).longValue())
                    .add("storageDays", ((Number) row[1]).longValue())
                    .add("pickedLines", ((Number) row[2]).longValue())
                    .add("shipments", ((Number) row[3]).longValue()));
        }
        return Json.createObjectBuilder().add("usage", usage).build();
    }
}
