package ma.upf.j2ee.backend.audit;

import jakarta.annotation.Priority;
import jakarta.ws.rs.Priorities;
import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.container.ContainerRequestFilter;
import jakarta.ws.rs.container.ContainerResponseContext;
import jakarta.ws.rs.container.ContainerResponseFilter;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.UriInfo;
import jakarta.ws.rs.ext.Provider;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;

@Provider
@Priority(Priorities.USER)
public class AuditRequestFilter implements ContainerRequestFilter, ContainerResponseFilter {
    @Context private HttpServletRequest request;

    @Override
    public void filter(ContainerRequestContext context) throws IOException {
        AuditRequestContext.setIp(request.getRemoteAddr());
    }

    @Override
    public void filter(ContainerRequestContext requestContext, ContainerResponseContext responseContext)
            throws IOException {
        AuditRequestContext.clear();
    }
}
