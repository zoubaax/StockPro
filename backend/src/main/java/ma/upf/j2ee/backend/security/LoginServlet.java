package ma.upf.j2ee.backend.security;

import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;

@WebServlet({"/login", "/Callback"})
public class LoginServlet extends HttpServlet {
    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response) throws IOException {
        var session = request.getSession(false);
        boolean portal = session != null && Boolean.TRUE.equals(session.getAttribute("returnToWarehousePortal"));
        if (portal) session.removeAttribute("returnToWarehousePortal");
        response.sendRedirect(request.getContextPath() + (portal ? "/internal/receiving" : "/"));
    }
}
