package ma.upf.stockpro.inventory;

import java.util.Collection;
import java.util.Map;
import jakarta.servlet.DispatcherType;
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
public class InventoryApplication {
    public static void main(String[] args) { SpringApplication.run(InventoryApplication.class, args); }

    @Bean
    SecurityFilterChain api(HttpSecurity http, @Value("${stockpro.core-client}") String coreClient) throws Exception {
        return http.sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .csrf(csrf -> csrf.disable())
                .authorizeHttpRequests(auth -> auth.dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                        .requestMatchers("/actuator/health", "/actuator/health/**", "/actuator/prometheus").permitAll()
                        .requestMatchers("/api/v1/inventory/**").hasAuthority("inventory.manage")
                        .anyRequest().denyAll())
                .oauth2ResourceServer(oauth -> oauth.jwt(jwt -> jwt.jwtAuthenticationConverter(token -> {
                    Map<String, Object> resources = token.getClaim("resource_access");
                    boolean clientAllowed = coreClient.equals(token.getClaimAsString("azp"));
                    boolean allowed = clientAllowed && resources != null
                            && resources.get("inventory-svc") instanceof Map<?, ?> service
                            && service.get("roles") instanceof Collection<?> roles && roles.contains("inventory.manage");
                    return new JwtAuthenticationToken(token, allowed
                            ? java.util.List.of(new SimpleGrantedAuthority("inventory.manage")) : java.util.List.of());
                }))).build();
    }
}
