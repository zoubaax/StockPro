package ma.upf.j2ee.backend.notifications;

import jakarta.inject.Inject;
import jakarta.security.enterprise.identitystore.openid.OpenIdContext;
import jakarta.ws.rs.*;
import jakarta.ws.rs.core.Response;
import ma.upf.j2ee.backend.catalog.CatalogException;

@Path("notifications")
@Produces("application/json")
public class NotificationResource {
    @Inject NotificationClient client;
    @Inject OpenIdContext identity;
    @jakarta.ws.rs.core.Context jakarta.servlet.http.HttpServletRequest request;
    @GET public Response history(@QueryParam("page") @DefaultValue("0") int page,
            @QueryParam("size") @DefaultValue("25") int size) {
        if(page<0 || page>10000 || size<1 || size>100) throw new CatalogException(400,"Invalid pagination.");
        request.getSession().setAttribute("notificationSubject", request.getUserPrincipal().getName());
        return forward("?page="+page+"&size="+size,"GET");
    }
    @PATCH @Path("{id}/read") public Response read(@PathParam("id") String id) {
        if(id.length()>300) throw new CatalogException(400,"Invalid notification.");
        return forward("/"+NotificationClient.encode(id)+"/read","PATCH");
    }
    private Response forward(String path,String method) {
        try {
            var accessToken = identity.getAccessToken();
            if (accessToken == null) return expiredSession();
            var result = client.notifications(path, method, accessToken.getToken(), null);
            if (result.statusCode() == 401) return expiredSession();
            if (result.statusCode() == 403) return Response.status(403).build();
            if(result.statusCode()==204) return Response.noContent().build();
            if(result.statusCode()==200 || result.statusCode()==404) return Response.status(result.statusCode()).entity(result.body()).build();
        } catch(IllegalStateException failure) { /* Return a safe availability message. */ }
        throw new CatalogException(503,"Notifications are temporarily unavailable.");
    }

    private Response expiredSession() {
        var session = request.getSession(false);
        if (session != null) session.invalidate();
        return Response.status(401).build();
    }
}
