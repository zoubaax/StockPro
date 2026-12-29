package ma.upf.stockpro.notification;

import java.util.Collection;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.web.SecurityFilterChain;

@SpringBootApplication
@org.springframework.scheduling.annotation.EnableScheduling

public class NotificationApplication {
    public static void main(String[] args) { SpringApplication.run(NotificationApplication.class, args); }

    @Bean
    JwtDecoder jwtDecoder(@Value("${stockpro.oidc.jwk-set-uri}") String jwkSetUri,
                          @Value("${stockpro.oidc.accepted-issuers}") String issuerList, @Value("${stockpro.core-client}") String coreClient) {
        var accepted = java.util.Arrays.stream(issuerList.split(",")).map(String::strip).filter(value -> !value.isEmpty()).collect(java.util.stream.Collectors.toSet());
        OAuth2TokenValidator<Jwt> issuerValidator = jwt -> accepted.contains(jwt.getClaimAsString("iss")) && coreClient.equals(jwt.getClaimAsString("azp"))
                ? OAuth2TokenValidatorResult.success()
                : OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token", "Token issuer is not trusted.", null));
        var decoder = NimbusJwtDecoder.withJwkSetUri(jwkSetUri).build();
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(new JwtTimestampValidator(), issuerValidator));
        return decoder;
    }

    @Bean
    SecurityFilterChain api(HttpSecurity http, @Value("${stockpro.core-client}") String coreClient) throws Exception {
        return http.sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .csrf(csrf -> csrf.disable())
                .authorizeHttpRequests(auth -> auth.dispatcherTypeMatchers(jakarta.servlet.DispatcherType.ERROR).permitAll()
                        .requestMatchers("/actuator/health", "/actuator/health/**", "/actuator/prometheus").permitAll()
                        .requestMatchers(org.springframework.http.HttpMethod.POST, "/api/v1/notifications").hasAuthority("notifications.publish")
                        .requestMatchers(org.springframework.http.HttpMethod.GET, "/api/v1/notifications").authenticated()
                        .requestMatchers(org.springframework.http.HttpMethod.PATCH, "/api/v1/notifications/*/read").authenticated()
                        .anyRequest().denyAll())
                .oauth2ResourceServer(oauth -> oauth.jwt(jwt -> jwt.jwtAuthenticationConverter(token -> {
                    Map<String, Object> resources = token.getClaim("resource_access");
                    boolean allowed = coreClient.equals(token.getClaimAsString("azp")) && resources != null
                            && resources.get("notification-svc") instanceof Map<?, ?> service
                            && service.get("roles") instanceof Collection<?> roles && roles.contains("notifications.publish");
                    return new JwtAuthenticationToken(token, allowed
                            ? java.util.List.of(new SimpleGrantedAuthority("notifications.publish")) : java.util.List.of());
                }))).build();
    }
}
