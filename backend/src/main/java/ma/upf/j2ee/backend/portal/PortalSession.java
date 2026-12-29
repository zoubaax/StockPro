package ma.upf.j2ee.backend.portal;

import jakarta.servlet.annotation.WebListener;
import jakarta.servlet.http.*;
import java.util.UUID;

@WebListener
public class PortalSession implements HttpSessionListener {
    @Override public void sessionCreated(HttpSessionEvent event) {
        event.getSession().setAttribute("portalCsrf", UUID.randomUUID().toString());
    }
}
