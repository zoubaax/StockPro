package ma.upf.j2ee.backend.catalog;

import jakarta.ejb.EJB;
import jakarta.ws.rs.*;
import java.time.LocalDate;
import java.util.List;
import static ma.upf.j2ee.backend.catalog.Catalog.*;

@Path("articles")
@Consumes("application/json")
@Produces("application/json")
public class ArticleResource {
    @EJB
    private ArticleService articles;
    @EJB
    private StockService stock;
    @EJB
    private HistoryService history;

    @GET @Path("clients")
    public List<Option> clients() {
        return articles.clients();
    }

    @POST
    public long create(ArticleInput input) {
        return articles.create(input);
    }

    @PUT @Path("{id}")
    public void update(@PathParam("id") long id, ArticleInput input) {
        articles.update(id, input);
    }

    @POST @Path("{id}/lots")
    public void lot(@PathParam("id") long id, LotInput input) {
        articles.addLot(id, input);
    }

    @POST @Path("{id}/archive")
    public void archive(@PathParam("id") long id, @QueryParam("version") Long version) {
        articles.archive(id, version);
    }

    @GET @Path("{id}/history")
    public Page<Event> history(@PathParam("id") long id, @QueryParam("page") int page) {
        return history.history(id, page);
    }

    @GET
    public Page<Row> search(@QueryParam("reference") String reference, @QueryParam("client") Long client,
            @QueryParam("lot") String lot, @QueryParam("location") String location,
            @QueryParam("expiry") String expiry, @QueryParam("quantity") Integer quantity,
            @QueryParam("archived") boolean archived, @QueryParam("page") int page,
            @QueryParam("size") @DefaultValue("20") int size) {
        try {
            return stock.search(new Filter(reference, client, lot, location,
                    expiry == null ? null : LocalDate.parse(expiry), quantity, archived, page, size));
        } catch (java.time.format.DateTimeParseException ex) {
            throw new CatalogException(400, "Invalid expiry date.");
        }
    }
}
