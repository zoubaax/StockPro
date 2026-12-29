package ma.upf.j2ee.backend.notifications;

import jakarta.servlet.http.HttpSession;
import jakarta.websocket.*;
import jakarta.websocket.server.*;
import java.io.IOException;
import java.net.URI;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

@ServerEndpoint(value="/notifications/live", configurator=NotificationSocket.Handshake.class)
public class NotificationSocket {
    private static final Set<Session> connections = ConcurrentHashMap.newKeySet();

    public static class Handshake extends ServerEndpointConfig.Configurator {
        @Override public boolean checkOrigin(String origin) {
            URI app = URI.create(System.getenv("STOCKPRO_APP_URL"));
            return (app.getScheme() + "://" + app.getAuthority()).equals(origin);
        }

        @Override public void modifyHandshake(ServerEndpointConfig config, HandshakeRequest request,
                                             HandshakeResponse response) {
            if (request.getHttpSession() instanceof HttpSession session)
                config.getUserProperties().put("session", session);
        }
    }

    private static String subject(Session socket) {
        try {
            if (socket.getUserProperties().get("session") instanceof HttpSession session)
                return (String) session.getAttribute("notificationSubject");
        } catch (IllegalStateException expired) {
            return null;
        }
        return null;
    }

    @OnOpen public void open(Session socket) throws IOException {
        if (subject(socket) == null) {
            socket.close(new CloseReason(CloseReason.CloseCodes.VIOLATED_POLICY, "Sign in required"));
            return;
        }
        connections.add(socket);
    }

    @OnClose public void close(Session socket) {
        connections.remove(socket);
    }

    static void refresh(String recipient) {
        for (Session socket : connections) {
            if (socket.isOpen() && recipient.equals(subject(socket)))
                socket.getAsyncRemote().sendText("refresh");
        }
    }
}
