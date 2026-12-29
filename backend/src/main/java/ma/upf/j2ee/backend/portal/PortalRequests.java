package ma.upf.j2ee.backend.portal;

import jakarta.servlet.*;
import jakarta.servlet.annotation.WebFilter;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.util.logging.Logger;

@WebFilter("/internal/*")
public class PortalRequests implements Filter {
    private static final Logger LOG = Logger.getLogger(PortalRequests.class.getName());

    @Override public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        var req = (HttpServletRequest) request;
        var res = (HttpServletResponse) response;
        long start = System.nanoTime();
        try {
            chain.doFilter(req, res);
        } finally {
            LOG.info(() -> req.getMethod() + " " + req.getServletPath() + " status=" + res.getStatus()
                    + " durationMs=" + (System.nanoTime() - start) / 1_000_000);
        }
    }
}
