package ma.upf.j2ee.backend.security;

import jakarta.inject.Inject;
import jakarta.security.enterprise.identitystore.openid.OpenIdContext;
import jakarta.json.Json;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;
import java.util.UUID;

@WebServlet("/logout")
public class LogoutServlet extends HttpServlet {
    private static final String TOKEN = "logout.csrf";

    @Inject
    private OpenIdContext oidc;

    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response) throws IOException {
        if (request.getUserPrincipal() == null) {
            response.sendError(401);
            return;
        }
        String token = UUID.randomUUID().toString();
        request.getSession().setAttribute(TOKEN, token);
        response.setHeader("Cache-Control", "no-store");
        if ("application/json".equals(request.getHeader("Accept"))) {
            response.setContentType("application/json");
            response.getWriter().write(Json.createObjectBuilder().add("csrf", token).build().toString());
            return;
        }
        response.setHeader("Content-Security-Policy", "default-src 'none'; frame-ancestors 'none'");
        response.setContentType("text/html;charset=UTF-8");
        response.getWriter().printf("""
                <!doctype html><html lang="en"><title>StockPro</title>
                <form method="post"><input type="hidden" name="csrf" value="%s">
                <button type="submit">Sign out of StockPro</button></form></html>
                """, token);
    }

    @Override
    protected void doPost(HttpServletRequest request, HttpServletResponse response)
            throws IOException {
        var session = request.getSession(false);
        String token = request.getParameter("csrf");
        if (session == null || token == null || !token.equals(session.getAttribute(TOKEN))) {
            response.sendError(403);
            return;
        }
        String logoutEndpoint = oidc.getProviderMetadata().getString("end_session_endpoint");
        session.invalidate();
        response.sendRedirect(logoutEndpoint);
    }
}
