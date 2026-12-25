package ma.upf.j2ee.backend.catalog;

import jakarta.ejb.*;
import jakarta.json.Json;
import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.*;
import jakarta.servlet.http.*;
import ma.upf.j2ee.backend.security.AccessDenied;
import java.io.IOException;

@WebServlet("/uploads")
@MultipartConfig(maxFileSize = DocumentContent.MAX_BYTES, maxRequestSize = DocumentContent.MAX_BYTES + 65536)
public class UploadServlet extends HttpServlet {
    @EJB
    private DocumentService documents;

    @Override
    protected void doPost(HttpServletRequest request, HttpServletResponse response) throws IOException {
        response.setHeader("Cache-Control", "no-store");
        response.setContentType("application/json");
        if (request.getUserPrincipal() == null) {
            response.setStatus(401);
            return;
        }
        if (!request.isUserInRole("ADMIN") || !"1".equals(request.getHeader("X-StockPro-Request"))) {
            response.setStatus(403);
            return;
        }
        try {
            long article = Long.parseLong(request.getParameter("article"));
            Part part = request.getPart("file");
            if (part == null) throw new CatalogException(400, "Missing file.");
            try (var input = part.getInputStream()) {
                var result = documents.upload(article, part.getSubmittedFileName(), part.getContentType(),
                        input.readNBytes(DocumentContent.MAX_BYTES + 1));
                response.setStatus(201);
                response.getWriter().write(Json.createObjectBuilder().add("id", result.id()).build().toString());
            }
        } catch (CatalogException ex) {
            response.setStatus(ex.status());
            response.getWriter().write(Json.createObjectBuilder().add("message", ex.getMessage()).build().toString());
        } catch (AccessDenied | EJBAccessException ex) {
            response.setStatus(403);
        } catch (IllegalStateException ex) {
            response.setStatus(413);
        } catch (ServletException | NumberFormatException ex) {
            response.setStatus(400);
        }
    }
}
