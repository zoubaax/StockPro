package ma.upf.j2ee.backend.orders;

import jakarta.ejb.EJB;
import jakarta.enterprise.context.RequestScoped;
import jakarta.inject.Inject;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.ws.rs.*;
import jakarta.ws.rs.core.Response;
import java.util.Map;
import ma.upf.j2ee.backend.catalog.Catalog.Page;
import static ma.upf.j2ee.backend.orders.Orders.*;

@Path("orders")
@RequestScoped
@Produces("application/json")
@Consumes("application/json")
public class OrderResource {
    @Inject private OrderWizard wizard;
    @EJB private OrderService orders;
    @EJB private ReservationService reservations;

    @POST @Path("{id}/reserve")
    public Response reserve(@PathParam("id") long id) {
        if (reservations.reserve(id)) return Response.noContent().build();
        return Response.status(409).entity(Map.of("code", "WAITLIST_AVAILABLE",
                "message", "Not enough stock is available for this order. No units were reserved.")).build();
    }

    @POST @Path("{id}/waitlist")
    public void waitlist(@PathParam("id") long id) {
        reservations.waitlist(id);
    }

    @POST @Path("{id}/validate")
    public void validate(@PathParam("id") long id) {
        reservations.validate(id);
    }

    @POST @Path("{id}/cancel")
    public void cancel(@PathParam("id") long id) {
        reservations.cancel(id);
    }

    @GET
    public Page<Summary> list(@QueryParam("page") int page) {
        return orders.list(page);
    }

    @GET @Path("context")
    public Context context() {
        return orders.context();
    }

    @GET @Path("products")
    public Page<Product> products(@QueryParam("q") @DefaultValue("") String search, @QueryParam("page") int page) {
        return orders.products(search, page);
    }

    @POST @Path("selection")
    public Basket select(@NotNull @Valid Selection selection) {
        return wizard.select(selection);
    }

    @POST @Path("review")
    public Review review(@NotNull @Valid Delivery delivery) {
        return wizard.review(delivery);
    }

    @POST @Path("discard")
    public void discard(@NotNull @Valid Confirmation input) {
        wizard.discard(input);
    }

    @POST
    public Summary confirm(@NotNull @Valid Confirmation input) {
        return wizard.confirm(input);
    }
}
