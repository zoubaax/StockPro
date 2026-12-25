package ma.upf.j2ee.backend.catalog;

import jakarta.ejb.EJB;
import jakarta.ws.rs.*;
import java.util.List;

import static ma.upf.j2ee.backend.catalog.Catalog.*;

@Path("warehouses")
@Produces("application/json")
@Consumes("application/json")
public class WarehouseResource {
    @EJB
    private WarehouseService service;

    @GET
    public List<Site> sites() {
        return service.sites();
    }

    @GET @Path("{id}/locations")
    public Page<Location> locations(@PathParam("id") long id, @QueryParam("page") int page) {
        return service.locations(id, page);
    }

    @POST
    public long create(SiteInput input) {
        return service.createWarehouse(input);
    }

    @POST @Path("{id}/zones")
    public long zone(@PathParam("id") long id, SiteInput input) {
        return service.createZone(id, input);
    }

    @POST @Path("zones/{id}/aisles")
    public long aisle(@PathParam("id") long id, SiteInput input) {
        return service.createAisle(id, input);
    }

    @POST @Path("aisles/{id}/locations")
    public long location(@PathParam("id") long id, SiteInput input) {
        return service.createLocation(id, input);
    }

    @PUT @Path("locations/{id}")
    public void configure(@PathParam("id") long id, SiteInput input) {
        service.configure(id, input);
    }
}
