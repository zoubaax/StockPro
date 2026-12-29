package ma.upf.j2ee.backend.notifications;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.json.*;
import java.io.StringReader;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import ma.upf.j2ee.backend.security.OidcConfig;

@ApplicationScoped
public class NotificationClient {
    @Inject OidcConfig config;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
    private final String base = System.getenv().getOrDefault("STOCKPRO_NOTIFICATION_URL", "http://127.0.0.1:8095");
    public HttpResponse<String> send(String url, String method, String token, String body) {
        try {
            return http.send(HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(10))
                .header("Authorization", "Bearer " + token).header("Content-Type", "application/json")
                .method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body)).build(), HttpResponse.BodyHandlers.ofString());
        } catch (InterruptedException e) { Thread.currentThread().interrupt(); throw new IllegalStateException("Notification request interrupted", e); }
        catch (java.io.IOException e) { throw new IllegalStateException("Notification service unavailable", e); }
    }
    public HttpResponse<String> notifications(String path, String method, String token, String body) {
        return send(base + "/api/v1/notifications" + path, method, token, body);
    }
    public String serviceToken() {
        try {
            String form = "grant_type=client_credentials&client_id=" + encode(config.getClientId()) + "&client_secret=" + encode(config.getSecret());
            var result = http.send(HttpRequest.newBuilder(URI.create(config.getIssuer()+"/protocol/openid-connect/token"))
                .timeout(Duration.ofSeconds(10)).header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(form)).build(), HttpResponse.BodyHandlers.ofString());
            if (result.statusCode()!=200) throw new IllegalStateException("Notification service authentication failed");
            try(var reader=Json.createReader(new StringReader(result.body()))) { return reader.readObject().getString("access_token"); }
        } catch (InterruptedException e) { Thread.currentThread().interrupt(); throw new IllegalStateException(e); }
        catch (java.io.IOException e) { throw new IllegalStateException(e); }
    }
    public static String encode(String value) { return URLEncoder.encode(value, StandardCharsets.UTF_8); }
}
