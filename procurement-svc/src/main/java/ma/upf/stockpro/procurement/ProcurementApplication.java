package ma.upf.stockpro.procurement;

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
import org.springframework.security.web.SecurityFilterChain;

@SpringBootApplication
public class ProcurementApplication {
    private static final String[] PROCUREMENT_API_PATHS = {
            "/api/v1/suppliers", "/api/v1/suppliers/**",
            "/api/v1/purchase-orders", "/api/v1/purchase-orders/**",
            "/api/v1/replenishment/**"
    };

    public static void main(String[] args) {
        SpringApplication.run(ProcurementApplication.class, args);
    }

    @Bean
    SecurityFilterChain api(HttpSecurity http, @Value("${stockpro.core-client}") String coreClient) throws Exception {
        return http.sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .csrf(csrf -> csrf.disable()) // Bearer tokens only. Browser sessions terminate at WildFly.
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/actuator/health", "/actuator/prometheus").permitAll()
                        .requestMatchers(PROCUREMENT_API_PATHS).hasAuthority("catalog.manage")
                        .anyRequest().denyAll())
                .oauth2ResourceServer(oauth -> oauth.jwt(jwt -> jwt.jwtAuthenticationConverter(token -> {
                    Map<String, Object> resources = token.getClaim("resource_access");
                    boolean allowed = coreClient.equals(token.getClaimAsString("azp")) && resources != null
                            && resources.get("procurement-svc") instanceof Map<?, ?> service
                            && service.get("roles") instanceof Collection<?> roles && roles.contains("catalog.manage");
                    return new JwtAuthenticationToken(token, allowed
                            ? java.util.List.of(new SimpleGrantedAuthority("catalog.manage")) : java.util.List.of());
                }))).build();
    }
}
