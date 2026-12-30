package ma.upf.j2ee.backend.reports;

import jakarta.ejb.EJB;
import jakarta.ws.rs.*;
import jakarta.ws.rs.core.Response;
import ma.upf.j2ee.backend.catalog.CatalogException;

import java.io.IOException;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;

@Path("warehouse-reports")
@Produces("application/json")
public class ReportResource {
    @EJB private WarehouseReports reports;

    public static class Filters {
        @QueryParam("warehouse") Long warehouse;
        @QueryParam("client") Long client;
        @QueryParam("family") Long family;
        @QueryParam("from") String from;
        @QueryParam("to") String to;
    }

    @GET @Path("options")
    public WarehouseReports.Options options() {
        return reports.options();
    }

    @GET
    public WarehouseReports.Report report(@BeanParam Filters filters) {
        try {
            return reports.report(filters.warehouse, filters.client, filters.family,
                    date(filters.from), date(filters.to));
        } catch (DateTimeParseException invalid) {
            throw new CatalogException(400, "Enter valid dates in YYYY-MM-DD format.");
        }
    }

    @GET @Path("pdf")
    @Produces("application/pdf")
    public Response pdf(@BeanParam Filters filters) throws IOException {
        return download(ReportPdf.render(report(filters)), "pdf", "application/pdf");
    }

    @GET @Path("xlsx")
    @Produces("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
    public Response excel(@BeanParam Filters filters) throws IOException {
        return download(ReportWorkbook.render(report(filters)), "xlsx",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
    }

    private static LocalDate date(String value) {
        return value == null ? null : LocalDate.parse(value);
    }

    private static Response download(byte[] content, String extension, String mediaType) {
        return Response.ok(content, mediaType)
                .header("Content-Disposition", "attachment; filename=stockpro-warehouse-report." + extension).build();
    }
}
