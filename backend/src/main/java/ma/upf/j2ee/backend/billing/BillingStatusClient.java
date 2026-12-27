package ma.upf.j2ee.backend.billing;

import jakarta.ejb.EJB;
import jakarta.ejb.Stateless;
import jakarta.ejb.TransactionAttribute;
import jakarta.ejb.TransactionAttributeType;
import jakarta.inject.Inject;
import jakarta.json.Json;
import ma.upf.j2ee.backend.catalog.CatalogException;
import ma.upf.j2ee.backend.security.OidcConfig;
import java.io.StringReader;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

@Stateless
@TransactionAttribute(TransactionAttributeType.NOT_SUPPORTED)
public class BillingStatusClient {
    @Inject private OidcConfig oidc;
    @EJB private BillingProjection projection;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();

    public int refresh(long clientId) {
        try {
            String form = "grant_type=client_credentials&client_id=" + encode(oidc.getClientId())
                    + "&client_secret=" + encode(oidc.getSecret());
            var tokenRequest = HttpRequest.newBuilder(URI.create(oidc.getIssuer() + "/protocol/openid-connect/token"))
                    .timeout(Duration.ofSeconds(5)).header("Content-Type", "application/x-www-form-urlencoded")
                    .POST(HttpRequest.BodyPublishers.ofString(form)).build();
            var tokenResponse = http.send(tokenRequest, HttpResponse.BodyHandlers.ofString());
            if (tokenResponse.statusCode() != 200) throw unavailable();
            String token;
            try (var reader = Json.createReader(new StringReader(tokenResponse.body()))) {
                token = reader.readObject().getString("access_token");
            }
            String baseUrl = System.getenv().getOrDefault("STOCKPRO_BILLING_URL", "http://127.0.0.1:8094");
            var statusRequest = HttpRequest.newBuilder(URI.create(baseUrl + "/api/v1/billing/status/" + clientId))
                    .timeout(Duration.ofSeconds(5)).header("Authorization", "Bearer " + token).GET().build();
            var statusResponse = http.send(statusRequest, HttpResponse.BodyHandlers.ofString());
            if (statusResponse.statusCode() != 200) throw unavailable();
            int count;
            try (var reader = Json.createReader(new StringReader(statusResponse.body()))) {
                count = reader.readObject().getInt("unpaidInvoices");
            }
            projection.store(clientId, count);
            return count;
        } catch (Exception failure) {
            if (failure instanceof CatalogException catalog) throw catalog;
            throw unavailable();
        }
    }
    private String encode(String value) { return URLEncoder.encode(value, StandardCharsets.UTF_8); }
    private CatalogException unavailable() { return new CatalogException(503, "Billing status unavailable. Try again later."); }
}
