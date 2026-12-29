package ma.upf.j2ee.backend.portal;

import jakarta.servlet.*;
import jakarta.servlet.annotation.WebFilter;
import jakarta.servlet.http.*;
import java.io.IOException;

@WebFilter("/internal/*")
public class PortalHeaders implements Filter {
    @Override public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        var req = (HttpServletRequest) request;
        var res = (HttpServletResponse) response;
        res.setHeader("Content-Security-Policy", "default-src 'none'; style-src 'self'; form-action 'self'; frame-ancestors 'none'; base-uri 'none'");
        res.setHeader("X-Content-Type-Options", "nosniff");
        res.setHeader("X-Frame-Options", "DENY");
        res.setHeader("Cache-Control", "no-store");
        if (req.isSecure()) res.setHeader("Strict-Transport-Security", "max-age=31536000");
        if ("POST".equals(req.getMethod())) {
            req.setCharacterEncoding("UTF-8");
            var session = req.getSession(false);
            Object expected = session == null ? null : session.getAttribute("portalCsrf");
            if (expected == null || !expected.equals(req.getParameter("csrf"))) {
                res.sendError(403);
                return;
            }
        }
        chain.doFilter(request, response);
    }
}
