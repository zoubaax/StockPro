package ma.upf.j2ee.backend.audit;

import jakarta.annotation.security.RolesAllowed;
import jakarta.ejb.Stateless;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.ws.rs.*;
import jakarta.ws.rs.core.Response;
import java.util.List;
import ma.upf.j2ee.backend.catalog.Catalog.Page;
import ma.upf.j2ee.backend.catalog.CatalogException;

@Stateless
@RolesAllowed("ADMIN")
@Path("admin/audit")
@Produces("application/json")
public class AuditResource {
    @PersistenceContext(unitName = "stockpro") private EntityManager em;

    public record Row(long id, String actor, String action, String entityType, Long entityId,
                      String occurredAt, String ipAddress) {}

    @GET
    public Page<Row> list(@QueryParam("q") @DefaultValue("") String q,
                          @QueryParam("page") @DefaultValue("0") int page,
                          @QueryParam("size") @DefaultValue("25") int size) {
        validate(q, page, size);
        var rows = em.createQuery("""
                select a from AuditEntry a
                where lower(a.actorSub) like :query or lower(a.action) like :query
                   or lower(a.entityType) like :query or lower(a.ipAddress) like :query
                order by a.occurredAt desc, a.id desc
                """, AuditEntry.class).setParameter("query", "%" + q.strip().toLowerCase() + "%")
                .setFirstResult(page * size).setMaxResults(size + 1).getResultList();
        return new Page<>(rows.stream().limit(size).map(a -> new Row(a.getId(), a.getActorSub(), a.getAction(),
                a.getEntityType(), a.getEntityId(), a.getOccurredAt().toString(), a.getIpAddress())).toList(),
                rows.size() > size);
    }

    @GET @Path("export") @Produces("text/csv; charset=utf-8")
    public Response export(@QueryParam("q") @DefaultValue("") String q) {
        validate(q, 0, 25);
        var rows = em.createQuery("""
                select a from AuditEntry a
                where lower(a.actorSub) like :query or lower(a.action) like :query
                   or lower(a.entityType) like :query or lower(a.ipAddress) like :query
                order by a.occurredAt desc, a.id desc
                """, AuditEntry.class).setParameter("query", "%" + q.strip().toLowerCase() + "%")
                .setMaxResults(10000).getResultList();
        var csv = new StringBuilder("id,actor,action,entity_type,entity_id,occurred_at,ip_address\r\n");
        for (var a : rows) csv.append(a.getId()).append(',').append(cell(a.getActorSub())).append(',')
                .append(cell(a.getAction())).append(',').append(cell(a.getEntityType())).append(',')
                .append(a.getEntityId() == null ? "" : a.getEntityId()).append(',')
                .append(cell(a.getOccurredAt().toString())).append(',').append(cell(a.getIpAddress())).append("\r\n");
        return Response.ok(csv.toString()).header("Content-Disposition", "attachment; filename=stockpro-audit.csv").build();
    }

    private String cell(String value) {
        String safe = value.replace("\"", "\"\"");
        if (!safe.isEmpty() && "=+-@\t\r".indexOf(safe.charAt(0)) >= 0) safe = "'" + safe;
        return "\"" + safe + "\"";
    }

    private void validate(String q, int page, int size) {
        if (q.length() > 120 || page < 0 || page > 1_000_000 || size < 1 || size > 100)
            throw new CatalogException(400, "Invalid audit filter or page.");
    }
}
