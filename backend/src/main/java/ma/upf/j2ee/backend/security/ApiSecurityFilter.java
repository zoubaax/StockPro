package ma.upf.j2ee.backend.security;

import jakarta.annotation.Priority;
import jakarta.ws.rs.Priorities;
import jakarta.ws.rs.container.*;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.ext.Provider;

import java.util.logging.Logger;

@Provider
@Priority(Priorities.AUTHENTICATION)
public class ApiSecurityFilter implements ContainerRequestFilter, ContainerResponseFilter {
    private static final Logger LOG = Logger.getLogger(ApiSecurityFilter.class.getName());

    @Override
    public void filter(ContainerRequestContext request) {
        if (request.getSecurityContext().getUserPrincipal() == null) {
            request.abortWith(Response.status(Response.Status.UNAUTHORIZED).build());
        } else if (!java.util.Set.of("GET", "HEAD", "OPTIONS").contains(request.getMethod())
                && !"1".equals(request.getHeaderString("X-StockPro-Request"))) {
            // Cross-origin forms cannot set this header. No cross-origin requests are enabled.
            request.abortWith(Response.status(Response.Status.FORBIDDEN).build());
        }
    }

    @Override
    public void filter(ContainerRequestContext request, ContainerResponseContext response) {
        response.getHeaders().putSingle("Cache-Control", "no-store");
        if (response.getStatus() == 403) {
            var principal = request.getSecurityContext().getUserPrincipal();
            LOG.warning(() -> "Access denied sub=" + (principal == null ? "anonymous" : principal.getName())
                    + " path=" + request.getUriInfo().getPath(false));
        }
    }
}
