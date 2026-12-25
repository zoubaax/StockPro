package ma.upf.j2ee.backend.catalog;

import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.ext.ExceptionMapper;
import jakarta.ws.rs.ext.Provider;
import java.util.Map;

@Provider
public class CatalogExceptionMapper implements ExceptionMapper<CatalogException> {
    @Override
    public Response toResponse(CatalogException error) {
        return Response.status(error.status()).type("application/json")
                .entity(Map.of("message", error.getMessage())).build();
    }
}
