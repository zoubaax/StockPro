package ma.upf.j2ee.backend.packing;

import jakarta.ejb.EJB;
import jakarta.ws.rs.*;
import ma.upf.j2ee.backend.catalog.Catalog.Page;
import static ma.upf.j2ee.backend.packing.PackingService.*;

@Path("packing")
@Produces("application/json")
@Consumes("application/json")
public class PackingResource {
    @EJB private PackingService service;

    @GET
    public Page<Job> list(@QueryParam("state") @DefaultValue("PREPAREE") String state,
                          @QueryParam("page") int page) {
        return service.list(state, page);
    }

    @POST @Path("{order}")
    public Job check(@PathParam("order") long id, Inspection input) {
        return service.check(id, input);
    }

    @POST @Path("{order}/parcels/{parcel}/release")
    public Job release(@PathParam("order") long id, @PathParam("parcel") long parcel, Release reason) {
        return service.release(id, parcel, reason);
    }
}
