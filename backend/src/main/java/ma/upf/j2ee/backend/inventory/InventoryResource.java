package ma.upf.j2ee.backend.inventory;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import jakarta.annotation.security.RolesAllowed;
import jakarta.ejb.*;
import jakarta.interceptor.Interceptors;
import jakarta.inject.Inject;
import jakarta.json.*;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import jakarta.ws.rs.*;
import jakarta.ws.rs.client.Client;
import jakarta.ws.rs.client.ClientBuilder;
import jakarta.ws.rs.client.Entity;
import jakarta.ws.rs.core.Form;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.SecurityContext;
import jakarta.ws.rs.core.Context;
import ma.upf.j2ee.backend.catalog.CatalogException;
import ma.upf.j2ee.backend.audit.AuditInterceptor;
import ma.upf.j2ee.backend.domain.Entrepot;
import ma.upf.j2ee.backend.domain.TypeEmplacement;
import ma.upf.j2ee.backend.security.AccessService;
import ma.upf.j2ee.backend.security.OidcConfig;
import java.io.StringReader;
import java.time.Instant;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;

@Stateless
@Interceptors(AuditInterceptor.class)
@RolesAllowed({"ADMIN", "CHEF_ENTREPOT", "PREPARATEUR"})
@Path("inventory")
@Consumes("application/json")
@Produces("application/json")
public class InventoryResource {
    @EJB private AccessService access;
    @Inject private OidcConfig oidc;
    @PersistenceContext(unitName="stockpro") private EntityManager em;
    @Context private SecurityContext security;
    private Client client;
    private String baseUrl;
    private String token;
    private Instant renewAt = Instant.EPOCH;

    public record CountInput(@NotNull UUID eventId, @Positive long warehouseId, @Positive long locationId,
            @Positive long articleId, @Min(0) int countedQuantity,
            @NotNull Instant observedAt) {}
    public record AnomalyInput(@NotNull UUID eventId, @Positive long warehouseId, @Positive Long locationId, @Positive Long articleId,
            @NotBlank @Pattern(regexp="CASSE|ECART|EMPLACEMENT_VIDE") String type,
            @NotBlank @Size(max=500) String description, @NotNull Instant observedAt) {}
    public record WarehouseOption(long id, String code, String name) {}
    public record LocationOption(long id, String code, String zone, String aisle) {}
    public record ArticleOption(long id, String reference, String designation) {}
    public record ColdZone(long id, long warehouseId, String warehouseCode, String code) {}
    public record ThresholdInput(@NotNull @DecimalMin("-100.00") @DecimalMax("100.00") BigDecimal minimumCelsius,
            @NotNull @DecimalMin("-100.00") @DecimalMax("100.00") BigDecimal maximumCelsius) {}
    public record TemperatureInput(@NotNull UUID eventId, @Positive long zoneId,
            @NotNull @DecimalMin("-100.00") @DecimalMax("100.00") BigDecimal temperatureCelsius,
            @NotNull Instant observedAt) {}

    @PostConstruct
    void start() {
        baseUrl = System.getenv().getOrDefault("STOCKPRO_INVENTORY_URL", "http://127.0.0.1:8093") + "/api/v1/inventory";
        client = ClientBuilder.newBuilder().connectTimeout(3, TimeUnit.SECONDS).readTimeout(8, TimeUnit.SECONDS).build();
    }

    @PreDestroy void stop() { client.close(); }

    @GET @Path("warehouses")
    public List<WarehouseOption> warehouses() {
        var caller = access.current();
        var query = em.createQuery(caller.roles().contains("ADMIN")
                ? "select e from Entrepot e order by e.code" : "select e from Entrepot e where e.id in :ids order by e.code",
                Entrepot.class);
        if (!caller.roles().contains("ADMIN")) {
            if (caller.warehouseIds().isEmpty()) return List.of();
            query.setParameter("ids", caller.warehouseIds());
        }
        return query.getResultList().stream().map(w -> new WarehouseOption(w.getId(), w.getCode(), w.getNom())).toList();
    }

    @GET @Path("warehouses/{id}/locations")
    public List<LocationOption> locations(@PathParam("id") long warehouseId) {
        var caller = access.current();
        authorizeWarehouse(caller, warehouseId);
        return em.createQuery("""
                select e.id,e.code,e.allee.zone.code,e.allee.code from Emplacement e
                where e.allee.zone.entrepot.id=:warehouse order by e.allee.zone.code,e.allee.code,e.code
                """, Object[].class).setParameter("warehouse", warehouseId).setMaxResults(500).getResultList()
                .stream().map(row -> new LocationOption((Long) row[0], (String) row[1], (String) row[2], (String) row[3])).toList();
    }

    @GET @Path("articles")
    public List<ArticleOption> articles(@QueryParam("q") @DefaultValue("") String q) {
        if (q.length() > 120) throw new CatalogException(400, "Invalid article search.");
        return em.createQuery("""
                select a.id,a.reference,a.designation from Article a where a.archiveLe is null
                  and (:q='' or locate(lower(:q),lower(concat(concat(a.reference,' '),a.designation)))>0)
                order by a.reference,a.id
                """, Object[].class).setParameter("q", q.strip().toLowerCase(java.util.Locale.ROOT))
                .setMaxResults(100).getResultList().stream()
                .map(row -> new ArticleOption((Long) row[0], (String) row[1], (String) row[2])).toList();
    }

    @POST @Path("counts")
    public Response count(@Valid CountInput input) {
        var caller = access.current();
        authorizeWarehouse(caller, input.warehouseId());
        boolean location = !em.createQuery("select e.id from Emplacement e where e.id=:location and e.allee.zone.entrepot.id=:warehouse", Long.class)
                .setParameter("location", input.locationId()).setParameter("warehouse", input.warehouseId())
                .setMaxResults(1).getResultList().isEmpty();
        if (!location) throw new CatalogException(400, "Location does not belong to the selected warehouse.");
        boolean article = !em.createQuery("select a.id from Article a where a.id=:id and a.archiveLe is null", Long.class)
                .setParameter("id", input.articleId()).setMaxResults(1).getResultList().isEmpty();
        if (!article) throw new CatalogException(400, "Article is not active.");
        Long expected = em.createQuery("select sum(s.quantite) from Stock s where s.emplacement.id=:location and s.lot.article.id=:article", Long.class)
                .setParameter("location", input.locationId()).setParameter("article", input.articleId()).getSingleResult();
        if (expected == null) expected = 0L;
        if (expected > Integer.MAX_VALUE) throw new CatalogException(400, "Expected quantity exceeds supported count range.");
        return submit("counts", Json.createObjectBuilder().add("eventId", input.eventId().toString())
                .add("warehouseId", input.warehouseId()).add("locationId", input.locationId())
                .add("articleId", input.articleId()).add("expectedQuantity", expected.intValue())
                .add("countedQuantity", input.countedQuantity()).add("actorSub", security.getUserPrincipal().getName())
                .add("observedAt", input.observedAt().toString()).build());
    }

    @POST @Path("anomalies")
    public Response anomaly(@Valid AnomalyInput input) {
        var caller = access.current();
        authorizeWarehouse(caller, input.warehouseId());
        if (input.locationId() != null && !em.createQuery("select e.id from Emplacement e where e.id=:location and e.allee.zone.entrepot.id=:warehouse", Long.class)
                .setParameter("location", input.locationId()).setParameter("warehouse", input.warehouseId())
                .setMaxResults(1).getResultList().isEmpty())
            throw new CatalogException(400, "Location does not belong to the selected warehouse.");
        if (input.articleId() != null && em.createQuery("select a.id from Article a where a.id=:id and a.archiveLe is null", Long.class)
                .setParameter("id", input.articleId()).setMaxResults(1).getResultList().isEmpty())
            throw new CatalogException(400, "Article is not active.");
        return submit("anomalies", Json.createObjectBuilder().add("eventId", input.eventId().toString())
                .add("warehouseId", input.warehouseId()).add("locationId", input.locationId() == null ? JsonValue.NULL : Json.createValue(input.locationId()))
                .add("articleId", input.articleId() == null ? JsonValue.NULL : Json.createValue(input.articleId()))
                .add("type", input.type()).add("description", input.description().strip())
                .add("actorSub", security.getUserPrincipal().getName()).add("observedAt", input.observedAt().toString()).build());
    }

    @GET @Path("cold-zones")
    public List<ColdZone> coldZones() {
        var caller = access.current();
        if (!caller.roles().contains("ADMIN") && caller.warehouseIds().isEmpty()) return List.of();
        var query = em.createQuery("""
                select distinct z.id,e.id,e.code,z.code from Zone z join z.entrepot e join z.allees a join a.emplacements p
                where p.typeEmplacement=:type
                """ + (caller.roles().contains("ADMIN") ? " order by e.code,z.code" : " and e.id in :ids order by e.code,z.code"), Object[].class)
                .setParameter("type", TypeEmplacement.FROID);
        if (!caller.roles().contains("ADMIN")) query.setParameter("ids", caller.warehouseIds());
        return query.getResultList().stream().map(row -> new ColdZone((Long) row[0], (Long) row[1], (String) row[2], (String) row[3])).toList();
    }

    @GET @Path("cold-zones/thresholds")
    public Response thresholds() {
        var caller = access.current();
        if (!caller.roles().contains("ADMIN") && caller.warehouseIds().isEmpty())
            return Response.ok("[]").type("application/json").build();
        return forward(scopedPath("cold-zones/thresholds"), "GET", null);
    }

    @PUT @Path("cold-zones/{zoneId}/threshold")
    @RolesAllowed({"ADMIN", "CHEF_ENTREPOT"})
    public Response threshold(@PathParam("zoneId") long zoneId, @Valid ThresholdInput input) {
        ColdZone zone = coldZone(zoneId);
        if (input.minimumCelsius().compareTo(input.maximumCelsius()) >= 0)
            throw new CatalogException(400, "Minimum temperature must be below maximum.");
        JsonObject body = Json.createObjectBuilder().add("warehouseId", zone.warehouseId())
                .add("minimumCelsius", input.minimumCelsius()).add("maximumCelsius", input.maximumCelsius())
                .add("actorSub", security.getUserPrincipal().getName()).build();
        return forward("cold-zones/" + zoneId + "/threshold", "PUT", body);
    }

    @POST @Path("temperatures")
    @RolesAllowed({"ADMIN", "CHEF_ENTREPOT", "PREPARATEUR"})
    public Response temperature(@Valid TemperatureInput input) {
        ColdZone zone = coldZone(input.zoneId());
        JsonObject body = Json.createObjectBuilder().add("eventId", input.eventId().toString())
                .add("warehouseId", zone.warehouseId()).add("zoneId", zone.id())
                .add("temperatureCelsius", input.temperatureCelsius()).add("actorSub", security.getUserPrincipal().getName())
                .add("observedAt", input.observedAt().toString()).build();
        return forward("temperatures", "POST", body);
    }

    @GET @Path("alerts")
    public Response alerts(@QueryParam("page") @DefaultValue("0") int page, @QueryParam("size") @DefaultValue("50") int size) {
        if (page < 0 || size < 1 || size > 100) throw new CatalogException(400, "Invalid alert filter.");
        var caller = access.current();
        if (!caller.roles().contains("ADMIN") && caller.warehouseIds().isEmpty())
            return Response.ok("[]").type("application/json").build();
        String path = scopedPath("alerts");
        return forward(path + (path.contains("?") ? "&" : "?") + "page=" + page + "&size=" + size, "GET", null);
    }

    private ColdZone coldZone(long zoneId) {
        var caller = access.current();
        var rows = em.createQuery("""
                select distinct z.id,e.id,e.code,z.code from Zone z join z.entrepot e join z.allees a join a.emplacements p
                where z.id=:zone and p.typeEmplacement=:type
                """ + (caller.roles().contains("ADMIN") ? "" : " and e.id in :ids"), Object[].class)
                .setParameter("zone", zoneId).setParameter("type", TypeEmplacement.FROID);
        if (!caller.roles().contains("ADMIN")) {
            if (caller.warehouseIds().isEmpty()) throw new CatalogException(403, "You are not assigned to this warehouse.");
            rows.setParameter("ids", caller.warehouseIds());
        }
        return rows.setMaxResults(1).getResultList().stream()
                .map(row -> new ColdZone((Long) row[0], (Long) row[1], (String) row[2], (String) row[3])).findFirst()
                .orElseThrow(() -> new CatalogException(404, "Cold zone not found in your warehouse scope."));
    }

    private String scopedPath(String path) {
        var caller = access.current();
        if (caller.roles().contains("ADMIN")) return path;
        return path + "?warehouseIds=" + encode(caller.warehouseIds().stream().map(String::valueOf).collect(java.util.stream.Collectors.joining(",")));
    }

    @GET @Path("anomalies")
    public Response anomalies(@QueryParam("status") @DefaultValue("") String status,
            @QueryParam("q") @DefaultValue("") String q, @QueryParam("page") @DefaultValue("0") int page,
            @QueryParam("size") @DefaultValue("25") int size) {
        var caller = access.current();
        if (q.length() > 120 || page < 0 || size < 1 || size > 100) throw new CatalogException(400, "Invalid anomaly filter.");
        String query = "?status=" + encode(status) + "&q=" + encode(q) + "&page=" + page + "&size=" + size;
        if (!caller.roles().contains("ADMIN")) {
            if (caller.warehouseIds().isEmpty()) return Response.ok("{\"items\":[],\"more\":false}").type("application/json").build();
            query += "&warehouseIds=" + encode(caller.warehouseIds().stream().map(String::valueOf).collect(java.util.stream.Collectors.joining(",")));
        }
        return forward("anomalies" + query, "GET", null);
    }

    @GET @Path("anomalies/{id}")
    public Response anomalyDetail(@PathParam("id") UUID id) {
        return scopedAnomaly(id, "");
    }

    @GET @Path("anomalies/{id}/history")
    public Response anomalyHistory(@PathParam("id") UUID id) {
        return scopedAnomaly(id, "/history");
    }

    @POST @Path("anomalies/{id}/transitions")
    @RolesAllowed({"ADMIN", "CHEF_ENTREPOT"})
    public Response transition(@PathParam("id") UUID id, @Valid TransitionInput input) {
        var caller = access.current();
        ensureScopedAnomaly(id, caller);
        JsonObject body = Json.createObjectBuilder().add("version", input.version()).add("status", input.status())
                .add("note", input.note().strip()).add("actorSub", security.getUserPrincipal().getName()).build();
        return forward("anomalies/" + id + "/transitions", "POST", body);
    }

    public record TransitionInput(@Min(0) long version,
            @NotBlank @Pattern(regexp="EN_VERIFICATION|CORRIGEE|REJETEE|CLOTUREE") String status,
            @NotBlank @Size(max=500) String note) {}

    private Response scopedAnomaly(UUID id, String suffix) {
        var caller = access.current();
        ensureScopedAnomaly(id, caller);
        return forward("anomalies/" + id + suffix, "GET", null);
    }

    private void ensureScopedAnomaly(UUID id, AccessService.Identity caller) {
        Response result = forward("anomalies/" + id, "GET", null);
        try (result) {
            if (result.getStatus() == 404) throw new CatalogException(404, "Anomaly not found.");
            if (result.getStatus() != 200) throw unavailable();
            try (var reader = Json.createReader(new StringReader(result.readEntity(String.class)))) {
                long warehouseId = reader.readObject().getJsonNumber("warehouseId").longValue();
                authorizeWarehouse(caller, warehouseId);
            }
        } catch (JsonException ex) { throw unavailable(); }
    }

    private String encode(String value) { return URLEncoder.encode(value, StandardCharsets.UTF_8); }

    private Response forward(String path, String method, JsonObject body) {
        try (var response = "GET".equals(method)
                ? client.target(baseUrl + "/" + path).request("application/json").header("Authorization", "Bearer " + serviceToken()).get()
                : "PUT".equals(method)
                    ? client.target(baseUrl + "/" + path).request("application/json").header("Authorization", "Bearer " + serviceToken()).put(Entity.json(body.toString()))
                    : client.target(baseUrl + "/" + path).request("application/json").header("Authorization", "Bearer " + serviceToken()).post(Entity.json(body.toString()))) {
            int status = response.getStatus();
            if (status == 401) renewAt = Instant.EPOCH;
            if (status != 200 && status != 202 && status != 400 && status != 404 && status != 409)
                throw unavailable();
            return Response.status(status).type("application/json").entity(response.readEntity(String.class)).build();
        } catch (ProcessingException | JsonException ex) { throw unavailable(); }
    }

    private void authorizeWarehouse(AccessService.Identity caller, long warehouseId) {
        if (!caller.roles().contains("ADMIN") && !caller.warehouseIds().contains(warehouseId))
            throw new CatalogException(403, "You are not assigned to this warehouse.");
    }

    private Response submit(String path, JsonObject body) {
        try (var response = client.target(baseUrl + "/" + path).request("application/json")
                .header("Authorization", "Bearer " + serviceToken()).post(Entity.json(body.toString()))) {
            int status = response.getStatus();
            if (status == 401) renewAt = Instant.EPOCH;
            if (status != 202 && status != 400 && status != 409) throw unavailable();
            return Response.status(status).type("application/json").entity(response.readEntity(String.class)).build();
        } catch (ProcessingException | JsonException ex) { throw unavailable(); }
    }

    private String serviceToken() {
        Instant now = Instant.now();
        if (now.isBefore(renewAt)) return token;
        var form = new Form().param("grant_type", "client_credentials").param("client_id", oidc.getClientId())
                .param("client_secret", oidc.getSecret());
        try (var response = client.target(oidc.getIssuer() + "/protocol/openid-connect/token")
                .request("application/json").post(Entity.form(form))) {
            if (response.getStatus() != 200) throw unavailable();
            try (var reader = Json.createReader(new StringReader(response.readEntity(String.class)))) {
                var credentials = reader.readObject(); token = credentials.getString("access_token");
                renewAt = now.plusSeconds(Math.max(15, credentials.getInt("expires_in", 0) - 30L));
                return token;
            }
        } catch (ProcessingException | JsonException ex) { throw unavailable(); }
    }

    private CatalogException unavailable() { return new CatalogException(503, "Inventory service unavailable. Try again later."); }
}
