package ma.upf.j2ee.backend.security;

import jakarta.ejb.EJB;
import jakarta.ws.rs.*;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

@Path("me")
@Produces(MediaType.APPLICATION_JSON)
public class IdentityResource {
    @EJB
    private AccessService access;

    @EJB
    private DashboardService dashboard;

    @GET
    @Path("dashboard")
    public DashboardService.Overview dashboard() {
        return dashboard.current();
    }

    @GET
    @Path("dashboard/activity")
    public DashboardService.Activity activity() {
        return dashboard.activity();
    }

    @GET
    public AccessService.Identity me() {
        return access.current();
    }

    @GET
    @Path("clients/{id}")
    public Response client(@PathParam("id") long id) {
        access.requireClient(id);
        return Response.noContent().build();
    }

    @GET
    @Path("warehouses/{id}")
    public Response warehouse(@PathParam("id") long id) {
        access.requireWarehouse(id);
        return Response.noContent().build();
    }

    @GET
    @Path("admin")
    public Response admin() {
        access.requireAdmin();
        return Response.noContent().build();
    }
}
