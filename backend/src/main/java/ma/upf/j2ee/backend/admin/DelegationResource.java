package ma.upf.j2ee.backend.admin;

import jakarta.ejb.EJB;
import jakarta.annotation.security.RolesAllowed;
import jakarta.ws.rs.*;
import java.util.List;

@Path("delegations")
@Consumes("application/json")
@Produces("application/json")
public class DelegationResource {
    @EJB private DelegationService service;

    @GET @RolesAllowed({"ADMIN", "CHEF_ENTREPOT"})
    public List<DelegationService.Row> list() { return service.list(); }

    @GET @Path("eligible") @RolesAllowed("CHEF_ENTREPOT")
    public List<DelegationService.WarehouseChoice> eligible() { return service.eligibleWarehouses(); }

    @GET @Path("managers") @RolesAllowed("CHEF_ENTREPOT")
    public List<DelegationService.ManagerChoice> managers() { return service.managers(); }

    @POST @RolesAllowed("CHEF_ENTREPOT")
    public DelegationService.Row create(DelegationService.Input input) { return service.create(input); }

    @DELETE @Path("{id}") @RolesAllowed("CHEF_ENTREPOT")
    public DelegationService.Row revoke(@PathParam("id") long id) { return service.revoke(id); }
}
