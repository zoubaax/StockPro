package ma.upf.j2ee.backend.admin;

import jakarta.annotation.security.RolesAllowed;
import jakarta.ejb.Stateless;
import jakarta.interceptor.Interceptors;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.PersistenceContext;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import jakarta.ws.rs.*;
import jakarta.json.JsonObject;
import ma.upf.j2ee.backend.audit.AuditInterceptor;
import ma.upf.j2ee.backend.catalog.Catalog.Page;
import ma.upf.j2ee.backend.catalog.CatalogException;
import ma.upf.j2ee.backend.domain.*;
import java.util.*;

@Stateless
@Interceptors(AuditInterceptor.class)
@RolesAllowed("ADMIN")
@Path("admin")
@Consumes("application/json")
@Produces("application/json")
public class AdminResource {
    private static final Set<String> ROLES = Set.of("ADMIN", "CHEF_ENTREPOT", "PREPARATEUR", "ACHETEUR",
            "TRANSITAIRE", "COMPTABLE", "CLIENT");
    @PersistenceContext(unitName = "stockpro") private EntityManager em;
    @jakarta.ejb.EJB private KeycloakAdministration keycloak;

    public record Account(String id, String username, String email, String firstName, String lastName,
                          boolean enabled, List<String> roles, Long clientId, Set<Long> warehouseIds) {}
    public record AccountInput(@NotBlank @Size(max=80) String username, @Email @NotBlank @Size(max=254) String email,
            @NotBlank @Size(max=80) String firstName, @NotBlank @Size(max=80) String lastName,
            @NotBlank @Size(min=12, max=128) String password, @Pattern(regexp="ADMIN|CHEF_ENTREPOT|PREPARATEUR|ACHETEUR|TRANSITAIRE|COMPTABLE|CLIENT") String role,
            Long clientId, List<@Positive Long> warehouseIds) {}
    public record AccountUpdate(@Email @NotBlank @Size(max=254) String email,
            @NotBlank @Size(max=80) String firstName, @NotBlank @Size(max=80) String lastName,
            boolean enabled, @Pattern(regexp="ADMIN|CHEF_ENTREPOT|PREPARATEUR|ACHETEUR|TRANSITAIRE|COMPTABLE|CLIENT") String role,
            Long clientId, List<@Positive Long> warehouseIds) {}
    public record ClientRow(long id, String code, String name, long version) {}
    public record ClientInput(@NotBlank @Size(max=40) String code, @NotBlank @Size(max=160) String name, Long version) {}
    public record WarehouseRow(long id, String code, String name, long version) {}
    public record WarehouseInput(@NotBlank @Size(max=40) String code, @NotBlank @Size(max=120) String name, Long version) {}

    @GET @Path("users")
    public Page<Account> users(@QueryParam("q") @DefaultValue("") String q,
                               @QueryParam("page") @DefaultValue("0") int page) {
        validatePage(q, page);
        var rows = keycloak.users(q.strip(), page * 20, 21);
        var items = rows.stream().limit(20).map(value -> {
            JsonObject user = value.asJsonObject();
            String id = user.getString("id");
            List<String> roles = keycloak.roles(id).stream().map(v -> v.asJsonObject().getString("name"))
                    .filter(ROLES::contains).toList();
            Utilisateur profile = profile(id);
            return new Account(id, user.getString("username", ""), user.getString("email", ""),
                    user.getString("firstName", ""), user.getString("lastName", ""), user.getBoolean("enabled", false),
                    roles, profile == null || profile.getClient() == null ? null : profile.getClient().getId(),
                    profile == null ? Set.of() : profile.getEntrepots().stream().map(Entrepot::getId)
                            .collect(java.util.stream.Collectors.toSet()));
        }).toList();
        return new Page<>(items, rows.size() > 20);
    }

    @POST @Path("users")
    public Account createUser(@Valid AccountInput input) {
        validateScope(input.role(), input.clientId(), input.warehouseIds());
        Client client = client(input.clientId());
        Set<Entrepot> warehouses = warehouses(input.warehouseIds());
        String id = keycloak.createUser(input.username().strip(), input.email().strip(), input.firstName().strip(),
                input.lastName().strip(), input.password());
        keycloak.setRole(id, input.role());
        var profile = new Utilisateur(id, client);
        profile.configurer(client, warehouses);
        em.persist(profile);
        em.flush();
        return new Account(id, input.username().strip(), input.email().strip(), input.firstName().strip(),
                input.lastName().strip(), true, List.of(input.role()), input.clientId(), ids(warehouses));
    }

    @PUT @Path("users/{id}")
    public Account updateUser(@PathParam("id") String id, @Valid AccountUpdate input) {
        validateId(id);
        validateScope(input.role(), input.clientId(), input.warehouseIds());
        Client client = client(input.clientId());
        Set<Entrepot> warehouses = warehouses(input.warehouseIds());
        keycloak.updateUser(id, input.enabled(), input.email().strip(), input.firstName().strip(), input.lastName().strip());
        keycloak.setRole(id, input.role());
        Utilisateur profile = profile(id);
        if (profile == null) { profile = new Utilisateur(id, client); em.persist(profile); }
        profile.configurer(client, warehouses);
        return new Account(id, "", input.email().strip(), input.firstName().strip(), input.lastName().strip(),
                input.enabled(), List.of(input.role()), input.clientId(), ids(warehouses));
    }

    @GET @Path("clients")
    public List<ClientRow> clients() {
        return em.createQuery("select c from Client c order by c.raisonSociale, c.id", Client.class).getResultList()
                .stream().map(c -> new ClientRow(c.getId(), c.getCode(), c.getRaisonSociale(), c.getVersion())).toList();
    }

    @POST @Path("clients")
    public ClientRow createClient(@Valid ClientInput input) {
        if (input.version() != null) throw invalid();
        var client = new Client(input.code().strip(), input.name().strip());
        em.persist(client); em.flush();
        return new ClientRow(client.getId(), client.getCode(), client.getRaisonSociale(), client.getVersion());
    }

    @PUT @Path("clients/{id}")
    public ClientRow updateClient(@PathParam("id") long id, @Valid ClientInput input) {
        if (input.version() == null) throw invalid();
        var client = em.find(Client.class, id, LockModeType.PESSIMISTIC_WRITE);
        if (client == null) throw new CatalogException(404, "Client not found.");
        if (client.getVersion() != input.version()) throw new CatalogException(409, "This client changed. Reload it.");
        if (!client.getCode().equals(input.code().strip())) throw new CatalogException(400, "Client codes cannot be changed.");
        client.modifier(client.getCode(), input.name().strip()); em.flush();
        return new ClientRow(client.getId(), client.getCode(), client.getRaisonSociale(), client.getVersion());
    }

    @GET @Path("warehouses")
    public List<WarehouseRow> warehouses() {
        return em.createQuery("select e from Entrepot e order by e.code, e.id", Entrepot.class).getResultList()
                .stream().map(e -> new WarehouseRow(e.getId(), e.getCode(), e.getNom(), e.getVersion())).toList();
    }

    @POST @Path("warehouses")
    public WarehouseRow createWarehouse(@Valid WarehouseInput input) {
        if (input.version() != null) throw invalid();
        var warehouse = new Entrepot(input.code().strip(), input.name().strip());
        em.persist(warehouse); em.flush();
        return new WarehouseRow(warehouse.getId(), warehouse.getCode(), warehouse.getNom(), warehouse.getVersion());
    }

    @PUT @Path("warehouses/{id}")
    public WarehouseRow updateWarehouse(@PathParam("id") long id, @Valid WarehouseInput input) {
        if (input.version() == null) throw invalid();
        var warehouse = em.find(Entrepot.class, id, LockModeType.PESSIMISTIC_WRITE);
        if (warehouse == null) throw new CatalogException(404, "Warehouse not found.");
        if (warehouse.getVersion() != input.version()) throw new CatalogException(409, "This warehouse changed. Reload it.");
        if (!warehouse.getCode().equals(input.code().strip())) throw new CatalogException(400, "Warehouse codes cannot be changed.");
        warehouse.renommer(input.name().strip()); em.flush();
        return new WarehouseRow(warehouse.getId(), warehouse.getCode(), warehouse.getNom(), warehouse.getVersion());
    }

    private Utilisateur profile(String id) {
        return em.createQuery("select u from Utilisateur u left join fetch u.client left join fetch u.entrepots where u.keycloakSub=:id",
                Utilisateur.class).setParameter("id", id).getResultStream().findFirst().orElse(null);
    }

    private Client client(Long id) {
        if (id == null) return null;
        var value = em.find(Client.class, id);
        if (value == null) throw new CatalogException(400, "Unknown client.");
        return value;
    }

    private Set<Entrepot> warehouses(List<Long> ids) {
        if (ids == null || ids.isEmpty()) return Set.of();
        var found = new HashSet<>(em.createQuery("select e from Entrepot e where e.id in :ids", Entrepot.class)
                .setParameter("ids", new HashSet<>(ids)).getResultList());
        if (found.size() != new HashSet<>(ids).size()) throw new CatalogException(400, "Unknown warehouse.");
        return found;
    }

    private Set<Long> ids(Set<Entrepot> warehouses) {
        return warehouses.stream().map(Entrepot::getId).collect(java.util.stream.Collectors.toSet());
    }

    private void validateScope(String role, Long client, List<Long> warehouses) {
        if (!ROLES.contains(role)) throw invalid();
        if ("CLIENT".equals(role) != (client != null)) throw new CatalogException(400, "Only CLIENT accounts need a client assignment.");
        if (("CHEF_ENTREPOT".equals(role) || "PREPARATEUR".equals(role)) && (warehouses == null || warehouses.isEmpty()))
            throw new CatalogException(400, "Warehouse staff need at least one warehouse assignment.");
    }

    private void validatePage(String q, int page) {
        if (q.length() > 120 || page < 0 || page > 1_000_000) throw invalid();
    }

    private void validateId(String id) {
        if (id == null || id.isBlank() || id.length() > 255 || id.contains("/")) throw invalid();
    }

    private CatalogException invalid() { return new CatalogException(400, "Check the administration fields."); }
}
