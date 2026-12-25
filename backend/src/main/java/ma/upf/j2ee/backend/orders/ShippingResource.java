package ma.upf.j2ee.backend.orders;

import jakarta.ejb.EJB;
import jakarta.ws.rs.*;
import ma.upf.j2ee.backend.catalog.Catalog.Page;
import static ma.upf.j2ee.backend.orders.ShippingService.*;

@Path("shipments")
@Produces("application/json")
@Consumes("application/json")
public class ShippingResource {
    @EJB private ShippingService shipping;

    @GET @Path("ready")
    public Page<Delivery> ready(@QueryParam("page") int page) {
        return shipping.ready(page);
    }

    @GET
    public Page<Delivery> history(@QueryParam("page") int page, @DefaultValue("") @QueryParam("q") String search) {
        return shipping.history(page, search);
    }

    @POST @Path("{order}/depart")
    public Delivery depart(@PathParam("order") long order, Departure input) {
        return shipping.depart(order, input);
    }
}
