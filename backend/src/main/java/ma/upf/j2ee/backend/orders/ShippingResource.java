package ma.upf.j2ee.backend.orders;

import jakarta.ejb.EJB;
import jakarta.ws.rs.*;
import jakarta.ws.rs.core.Response;
import java.io.IOException;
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

    @GET @Path("{order}/delivery-note.pdf")
    @Produces("application/pdf")
    public Response note(@PathParam("order") long id) throws IOException {
        var data = shipping.document(id, false);
        return download("stockpro-delivery-" + id, ShippingPdf.deliveryNote(data));
    }

    @GET @Path("{order}/labels.pdf")
    @Produces("application/pdf")
    public Response labels(@PathParam("order") long id) throws IOException {
        var data = shipping.document(id, true);
        return download("stockpro-labels-" + id, ShippingPdf.labels(data));
    }

    private Response download(String name, byte[] pdf) {
        return Response.ok(pdf, "application/pdf")
                .header("Content-Disposition", "attachment; filename=\"" + name + ".pdf\"")
                .header("X-Content-Type-Options", "nosniff").build();
    }

    @POST @Path("{order}/depart")
    public Delivery depart(@PathParam("order") long order, Departure input) {
        return shipping.depart(order, input);
    }
}
