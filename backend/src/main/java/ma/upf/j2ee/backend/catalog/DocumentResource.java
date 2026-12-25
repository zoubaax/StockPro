package ma.upf.j2ee.backend.catalog;

import jakarta.ejb.EJB;
import jakarta.ws.rs.*;
import jakarta.ws.rs.core.Response;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;

@Path("articles/{article}/documents")
public class DocumentResource {
    @EJB
    private DocumentService documents;

    @GET
    @Produces("application/json")
    public List<Catalog.Document> list(@PathParam("article") long article) {
        return documents.list(article);
    }

    @GET @Path("{id}")
    public Response download(@PathParam("article") long article, @PathParam("id") long id) {
        var file = documents.download(article, id);
        String encoded = URLEncoder.encode(file.metadata().name(), StandardCharsets.UTF_8).replace("+", "%20");
        return Response.ok(file.bytes(), file.metadata().mime())
                .header("Content-Disposition", "attachment; filename*=UTF-8''" + encoded)
                .header("X-Content-Type-Options", "nosniff").build();
    }
}
