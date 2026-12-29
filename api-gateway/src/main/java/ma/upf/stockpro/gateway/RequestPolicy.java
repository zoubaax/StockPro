package ma.upf.stockpro.gateway;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.core.Ordered;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

@Component
class RequestPolicy implements GlobalFilter, Ordered {
    private static final String REQUEST_ID = "X-Correlation-Id";
    private record Window(long minute, int requests) {}
    private final Cache<String, Window> windows = Caffeine.newBuilder()
            .expireAfterAccess(Duration.ofMinutes(2)).maximumSize(100_000).build();

    @Override public int getOrder() { return -10; }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        String id = UUID.randomUUID().toString();
        exchange.getResponse().getHeaders().set(REQUEST_ID, id);
        return exchange.getPrincipal().flatMap(principal -> {
            long minute = Instant.now().getEpochSecond() / 60;
            Window window = windows.asMap().compute(principal.getName(), (key, prior) ->
                    prior == null || prior.minute() != minute ? new Window(minute, 1)
                            : new Window(minute, Math.min(101, prior.requests() + 1)));
            if (window.requests() > 100) {
                exchange.getResponse().setStatusCode(HttpStatus.TOO_MANY_REQUESTS);
                exchange.getResponse().getHeaders().set("Retry-After", Long.toString(60 - Instant.now().getEpochSecond() % 60));
                return exchange.getResponse().setComplete();
            }
            return chain.filter(exchange.mutate().request(req -> req.headers(headers -> headers.set(REQUEST_ID, id))).build());
        });
    }
}
