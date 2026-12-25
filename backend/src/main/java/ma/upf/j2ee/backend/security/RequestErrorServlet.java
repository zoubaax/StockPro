package ma.upf.j2ee.backend.security;

import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;
import java.util.NoSuchElementException;

@WebServlet("/internal-error")
public class RequestErrorServlet extends HttpServlet {
    @Override
    protected void service(HttpServletRequest request, HttpServletResponse response) throws IOException {
        response.setHeader("Cache-Control", "no-store");
        response.setHeader("Referrer-Policy", "no-referrer");
        // Soteria 4.0.2 reads the saved original request before checking OIDC state.
        if ((request.getContextPath() + "/Callback").equals(request.getAttribute(RequestDispatcher.ERROR_REQUEST_URI))
                && request.getAttribute(RequestDispatcher.ERROR_EXCEPTION) instanceof NoSuchElementException) {
            response.sendRedirect(request.getContextPath() + "/?login=expired");
            return;
        }
        response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
        response.setContentType("text/plain;charset=UTF-8");
        response.getWriter().write("StockPro could not complete this request.");
    }
}
