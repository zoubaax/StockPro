package ma.upf.j2ee.backend;

import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;

@WebServlet({"/articles", "/locations", "/delegations", "/inventory", "/inventory-alerts",
        "/billing", "/anomaly-review", "/receptions", "/picking-waves", "/packing",
        "/outbound-orders", "/shipments", "/suppliers", "/purchase-orders", "/replenishment",
        "/administration", "/audit-log", "/warehouse-reports", "/notifications", "/my-access"})
public class WorkspaceServlet extends HttpServlet {
    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        request.getRequestDispatcher("/index.html").forward(request, response);
    }
}
