package ma.upf.j2ee.backend.orders;

import jakarta.ejb.EJB;
import jakarta.ws.rs.*;
import ma.upf.j2ee.backend.catalog.Catalog.Page;
import static ma.upf.j2ee.backend.orders.PickingService.*;

@Path("waves")
@Produces("application/json")
@Consumes("application/json")
public class PickingResource {
    @EJB private PickingService service;

    @GET @Path("options")
    public Options options(@QueryParam("warehouse") long warehouse) {
        return service.options(warehouse);
    }

    @GET
    public Page<Wave> list(@QueryParam("completed") boolean completed, @QueryParam("page") int page) {
        return service.list(completed, page);
    }

    @POST
    public long create(Assignment assignment) {
        return service.create(assignment);
    }

    @POST @Path("{id}/picks/{reservation}")
    public void pick(@PathParam("id") long id, @PathParam("reservation") long reservation) {
        service.pick(id, reservation);
    }
}
