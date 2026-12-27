package ma.upf.j2ee.backend.admin;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import jakarta.ejb.Stateless;
import jakarta.json.*;
import jakarta.ws.rs.ProcessingException;
import jakarta.ws.rs.client.Client;
import jakarta.ws.rs.client.ClientBuilder;
import jakarta.ws.rs.client.Entity;
import jakarta.ws.rs.core.Form;
import jakarta.ws.rs.core.Response;
import ma.upf.j2ee.backend.catalog.CatalogException;
import ma.upf.j2ee.backend.security.OidcConfig;
import jakarta.inject.Inject;
import java.io.StringReader;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.concurrent.TimeUnit;

@Stateless
public class KeycloakAdministration {
    @Inject private OidcConfig oidc;
    private Client client;
    private String token;
    private Instant renewAt = Instant.EPOCH;

    @PostConstruct
    void start() {
        client = ClientBuilder.newBuilder().connectTimeout(3, TimeUnit.SECONDS).readTimeout(8, TimeUnit.SECONDS).build();
    }

    @PreDestroy
    void stop() { client.close(); }

    public JsonArray users(String search, int first, int max) {
        String path = "users?first=" + first + "&max=" + max + "&search=" + encode(search);
        return get(path).readArray();
    }

    public JsonArray roles(String userId) { return get("users/" + segment(userId) + "/role-mappings/realm").readArray(); }

    public boolean hasRole(String userId, String roleName) {
        return roles(userId).stream().map(JsonValue::asJsonObject)
                .anyMatch(role -> roleName.equals(role.getString("name", "")));
    }

    public String createUser(String username, String email, String firstName, String lastName, String password) {
        var credentials = Json.createObjectBuilder().add("type", "password").add("value", password)
                .add("temporary", true).build();
        var body = Json.createObjectBuilder().add("username", username).add("email", email)
                .add("firstName", firstName).add("lastName", lastName).add("enabled", true)
                .add("emailVerified", false).add("credentials", Json.createArrayBuilder().add(credentials)).build();
        try (var response = request("users").post(Entity.json(body.toString()))) {
            int status = response.getStatus();
            if (status == 409) throw new CatalogException(409, "Username or email already exists in Keycloak.");
            if (status != 201) throw unavailable();
            var location = response.getLocation();
            if (location == null) throw unavailable();
            return location.getPath().substring(location.getPath().lastIndexOf('/') + 1);
        } catch (ProcessingException ex) { throw unavailable(); }
    }

    public void updateUser(String userId, boolean enabled, String email, String firstName, String lastName) {
        var body = Json.createObjectBuilder().add("id", userId).add("enabled", enabled).add("email", email)
                .add("firstName", firstName).add("lastName", lastName).build();
        call("users/" + segment(userId), "PUT", body, 204);
    }

    public void setRole(String userId, String roleName) {
        var existing = roles(userId);
        var known = Json.createArrayBuilder();
        existing.stream().map(JsonValue::asJsonObject).filter(r -> role(r.getString("name", "")))
                .forEach(r -> known.add(Json.createObjectBuilder().add("id", r.getString("id"))
                        .add("name", r.getString("name"))));
        JsonArray removals = known.build();
        if (!removals.isEmpty()) call("users/" + segment(userId) + "/role-mappings/realm", "DELETE", removals, 204);
        JsonObject role = get("roles/" + encode(roleName)).readObject();
        var one = Json.createArrayBuilder().add(Json.createObjectBuilder().add("id", role.getString("id"))
                .add("name", role.getString("name"))).build();
        call("users/" + segment(userId) + "/role-mappings/realm", "POST", one, 204);
    }

    private boolean role(String name) {
        return switch (name) {
            case "ADMIN", "CHEF_ENTREPOT", "PREPARATEUR", "ACHETEUR", "TRANSITAIRE", "COMPTABLE", "CLIENT" -> true;
            default -> false;
        };
    }

    private JsonReader get(String path) {
        try (var response = request(path).get()) {
            if (response.getStatus() != 200) throw unavailable();
            return Json.createReader(new StringReader(response.readEntity(String.class)));
        } catch (ProcessingException | JsonException ex) { throw unavailable(); }
    }

    private void call(String path, String method, JsonValue body, int expected) {
        try (var response = request(path).method(method, Entity.json(body.toString()))) {
            if (response.getStatus() == 401) renewAt = Instant.EPOCH;
            if (response.getStatus() != expected) throw unavailable();
        } catch (ProcessingException ex) { throw unavailable(); }
    }

    private jakarta.ws.rs.client.Invocation.Builder request(String path) {
        String base = oidc.getIssuer().replaceAll("/realms/[^/]+$", "") + "/admin/realms/stockpro/";
        return client.target(base + path).request("application/json").header("Authorization", "Bearer " + serviceToken());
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
                var credentials = reader.readObject();
                token = credentials.getString("access_token");
                renewAt = now.plusSeconds(Math.max(15, credentials.getInt("expires_in", 0) - 30L));
                return token;
            }
        } catch (ProcessingException | JsonException ex) { throw unavailable(); }
    }

    private String segment(String value) { return encode(value); }
    private String encode(String value) { return URLEncoder.encode(value, StandardCharsets.UTF_8); }
    private CatalogException unavailable() { return new CatalogException(503, "Keycloak administration unavailable."); }
}
