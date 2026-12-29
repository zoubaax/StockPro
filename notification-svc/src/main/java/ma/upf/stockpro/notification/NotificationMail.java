package ma.upf.stockpro.notification;

import java.time.Instant;
import java.util.Map;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.*;
import org.springframework.http.MediaType;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.client.RestClient;
import ma.upf.stockpro.notification.NotificationController.Notification;

@Component
class NotificationMail {
    private final MongoTemplate database;
    private final JavaMailSender mail;
    private final RestClient http = RestClient.create();
    private final String adminUrl;
    private final String tokenUrl;
    private final String client;
    private final String secret;

    NotificationMail(MongoTemplate database, JavaMailSender mail,
            @Value("${STOCKPRO_ADMIN_URL}") String adminUrl,
            @Value("${STOCKPRO_TOKEN_URL}") String tokenUrl,
            @Value("${stockpro.core-client}") String client,
            @Value("${STOCKPRO_OIDC_SECRET}") String secret) {
        this.database = database;
        this.mail = mail;
        this.adminUrl = adminUrl;
        this.tokenUrl = tokenUrl;
        this.client = client;
        this.secret = secret;
    }

    @Scheduled(fixedDelay = 5000)
    void deliver() {
        for (int attempt = 0; attempt < 50; attempt++) {
            Instant now = Instant.now();
            Query pending = Query.query(Criteria.where("emailSentAt").is(null)
                    .and("emailSkipped").ne(true)
                    .orOperator(Criteria.where("retryAfter").is(null), Criteria.where("retryAfter").lte(now)));
            Notification notice = database.findAndModify(pending, Update.update("retryAfter", now.plusSeconds(120)), Notification.class);
            if (notice == null) return;
            try {
                String address = addressFor(notice.recipient());
                Update result = new Update().unset("retryAfter");
                if (address == null) {
                    result.set("emailSkipped", true);
                } else {
                    SimpleMailMessage message = new SimpleMailMessage();
                    message.setFrom("notifications@stockpro.test");
                    message.setTo(address);
                    message.setSubject("StockPro | " + notice.title().replaceAll("[\r\n]", " "));
                    message.setText(notice.message());
                    mail.send(message);
                    result.set("emailSentAt", Instant.now());
                }
                database.updateFirst(Query.query(Criteria.where("_id").is(notice.id())), result, Notification.class);
            } catch (RuntimeException failure) {
                LoggerFactory.getLogger(NotificationMail.class).warn("Email retry scheduled: {}", failure.getClass().getSimpleName());
            }
        }
    }

    private String addressFor(String recipient) {
        var form = new LinkedMultiValueMap<String, String>();
        form.add("grant_type", "client_credentials");
        form.add("client_id", client);
        form.add("client_secret", secret);
        var token = http.post().uri(tokenUrl).contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body(form).retrieve().body(Map.class);
        var user = http.get().uri(adminUrl + "/users/{id}", recipient)
                .headers(headers -> headers.setBearerAuth((String) token.get("access_token")))
                .retrieve().body(Map.class);
        return Boolean.TRUE.equals(user.get("enabled")) && Boolean.TRUE.equals(user.get("emailVerified"))
                ? (String) user.get("email") : null;
    }
}
