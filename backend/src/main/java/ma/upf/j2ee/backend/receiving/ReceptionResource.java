package ma.upf.j2ee.backend.receiving;

import jakarta.ejb.EJB;
import jakarta.ws.rs.*;
import ma.upf.j2ee.backend.catalog.Catalog;
import java.util.List;
import static ma.upf.j2ee.backend.receiving.Receiving.*;

@Path("receptions")
@Produces("application/json")
@Consumes("application/json")
public class ReceptionResource {
    @EJB
    private ReceptionService service;
    @EJB private DockService docks;

    @GET
    public Catalog.Page<Receipt> list(@QueryParam("completed") boolean completed, @QueryParam("page") int page) {
        return service.list(completed, page, null);
    }

    @GET @Path("schedule")
    public Catalog.Page<Receipt> schedule(@QueryParam("day") String day, @QueryParam("page") int page) {
        try {
            if (day != null) return service.list(false, page, java.time.LocalDate.parse(day));
        } catch (java.time.format.DateTimeParseException invalid) {
            throw new BadRequestException();
        }
        throw new BadRequestException();
    }

    @PUT @Path("{id}/dock")
    public void book(@PathParam("id") long id, Booking input) {
        docks.book(id, input);
    }

    @DELETE @Path("{id}/dock")
    public void clear(@PathParam("id") long id, @QueryParam("version") Long version) {
        docks.clear(id, version);
    }

    @GET @Path("operators")
    public List<Long> operators(@QueryParam("warehouse") long warehouse) {
        return service.operators(warehouse);
    }

    @POST
    public long announce(Notice notice) {
        return service.announce(notice);
    }

    @POST @Path("{id}/suggestions")
    public List<Placement> suggest(@PathParam("id") long id, Inspection input) {
        return service.suggest(id, input);
    }

    @POST @Path("{id}/confirm")
    public Receipt confirm(@PathParam("id") long id, Inspection input) {
        return service.confirm(id, input);
    }
}
