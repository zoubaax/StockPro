package ma.upf.stockpro.gateway;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.gateway.route.RouteLocator;
import org.springframework.cloud.gateway.route.builder.RouteLocatorBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.web.server.SecurityWebFilterChain;

@SpringBootApplication
public class GatewayApplication {
    public static void main(String[] args) {
        SpringApplication.run(GatewayApplication.class, args);
    }

    @Bean
    RouteLocator routes(RouteLocatorBuilder builder) {
        var routes = builder.routes();
        for (String service : new String[] {"procurement-svc", "inventory-svc", "billing-service", "notification-svc"}) {
            routes.route(service, route -> route.path("/services/" + service + "/api/v1/**")
                    .filters(filters -> filters.stripPrefix(2))
                    .uri("lb://" + service));
        }
        return routes.build();
    }

    @Bean
    SecurityWebFilterChain security(ServerHttpSecurity http) {
        return http.csrf(ServerHttpSecurity.CsrfSpec::disable)
                .authorizeExchange(routes -> routes
                    .pathMatchers(HttpMethod.GET, "/actuator/health", "/actuator/prometheus").permitAll()
                    .pathMatchers("/services/*/api/v1/*/notification-outbox/**").denyAll()
                    .pathMatchers("/services/*/api/v1/**").authenticated()
                    .anyExchange().denyAll())
                .oauth2ResourceServer(oauth -> oauth.jwt(jwt -> {}))
                .build();
    }
}
