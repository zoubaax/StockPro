package ma.upf.j2ee.backend.reports;

final class ReportQueries {
    private ReportQueries() {}

    static final String SCOPE = """
        with sites as (
            select id from entrepot where id in (:sites)
        ), locations as (
            select e.id, e.bloque
            from emplacement e join allee a on a.id=e.allee_id join zone z on z.id=a.zone_id
            join sites w on w.id=z.entrepot_id
        ), articles as (
            select id from article
            where (cast(:client as bigint) is null or client_id=:client)
              and (cast(:family as bigint) is null or famille_id=:family)
        ), lots as (
            select l.id from lot l join articles a on a.id=l.article_id
        ), movements as (
            select m.*, src.id is not null as leaves_scope, dst.id is not null as enters_scope
            from mouvement_stock m join lots l on l.id=m.lot_id
            left join locations src on src.id=m.source_id left join locations dst on dst.id=m.destination_id
            where m.valide_le>=:start and (src.id is not null or dst.id is not null)
        )
        """;

    static final String STOCK = """
        , current_stock as (
            select coalesce(sum(s.quantite),0) as units,
                count(distinct s.emplacement_id) filter (where not e.bloque and s.quantite>0) as occupied
            from stock s join lots l on l.id=s.lot_id join locations e on e.id=s.emplacement_id
        ), movement_totals as (
            select
                coalesce(sum(case when enters_scope then quantite else 0 end
                    - case when leaves_scope then quantite else 0 end),0) as delta_open,
                coalesce(sum(case when enters_scope then quantite else 0 end
                    - case when leaves_scope then quantite else 0 end)
                    filter (where valide_le>=:end),0) as delta_close,
                coalesce(sum(quantite) filter
                    (where type_mouvement='SORTIE' and valide_le<:end),0) as shipped_units
            from movements
        )
        select units, occupied, (select count(*) from locations where not bloque),
            units-delta_open, units-delta_close, shipped_units
        from current_stock cross join movement_totals
        """;

    static final String ACTIVITY = """
        , picked_lines as (
            select l.id, o.vague_id, max(m.valide_le) as finished
            from reservation r join ligne_commande l on l.id=r.ligne_id
            join articles a on a.id=l.article_id join commande_sortie o on o.id=l.commande_id
            join sites w on w.id=o.entrepot_id
            left join mouvement_stock m on m.id=r.sortie_id
            where o.vague_id is not null
            group by l.id,o.vague_id
            having count(m.id)=count(*) and max(m.valide_le)>=:start and max(m.valide_le)<:end
        ), picking_hours as (
            select sum(extract(epoch from least(v.terminee_le,:end)-greatest(v.cree_le,:start)))/3600 as hours
            from vague v where v.terminee_le is not null and v.terminee_le>v.cree_le
              and v.id in (select vague_id from picked_lines)
        ), checked as (
            select count(*) as parcels,
                count(*) filter (where abs(c.poids_mesure-c.poids_theorique)>c.poids_theorique*0.05) as errors
            from colis c join commande_sortie o on o.id=c.commande_id join sites w on w.id=o.entrepot_id
            where c.controle_le>=:start and c.controle_le<:end and exists (
                select from contenu_colis cc join ligne_commande l on l.id=cc.ligne_id
                join articles a on a.id=l.article_id where cc.colis_id=c.id
            )
        ), stored as (
            select r.id, max(m.valide_le) as finished, r.debut_quai
            from movements m join ligne_reception lr on lr.id=m.ligne_reception_id
            join reception r on r.id=lr.reception_id join sites w on w.id=r.entrepot_id
            group by r.id,r.debut_quai
            having max(m.valide_le)<:end
        ), dispatched as (
            select e.depart_le
            from expedition e join commande_sortie o on o.id=e.commande_id join sites w on w.id=o.entrepot_id
            where e.depart_le>=:start and e.depart_le<:end and exists (
                select from ligne_commande l join articles a on a.id=l.article_id where l.commande_id=o.id
            )
        ), events as (
            select finished as at,1 as picked,0 as receipts,0 as shipments from picked_lines
            union all select finished,0,1,0 from stored
            union all select depart_le,0,0,1 from dispatched
        ), days as (
            select cast(at at time zone 'Africa/Casablanca' as date) as day,
                sum(picked) as picked, sum(receipts) as receipts, sum(shipments) as shipments
            from events group by 1
        ), summary as (
            select (select count(*) from picked_lines l join vague v on v.id=l.vague_id
                    where v.terminee_le is not null and v.terminee_le>v.cree_le) as lines,
                (select hours from picking_hours) as hours, parcels, errors,
                (select avg(extract(epoch from finished-debut_quai))/3600
                  from stored where finished>=debut_quai) as putaway_hours
            from checked
        )
        select day, picked, receipts, shipments, lines, hours, parcels, errors, putaway_hours
        from summary left join days on true order by day
        """;
}
