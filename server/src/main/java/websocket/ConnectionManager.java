package websocket;

import com.google.gson.Gson;
import org.eclipse.jetty.websocket.api.Session;
import websocket.messages.ServerMessage;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public class ConnectionManager {
    public record Membership(
            int gameID, String authToken, String username, String role) {
        public boolean isObserver() {
            return "an observer".equals(role);
        }
    }

    private final Gson gson = new Gson();
    private final Map<Session, Membership> memberships = new ConcurrentHashMap<>();

    public Membership getMembership(Session session) {
        return memberships.get(session);
    }

    public void addConnection(Session session, Membership membership) {
        memberships.put(session, membership);
    }

    public void removeConnection(Session session) {
        memberships.remove(session);
    }

    public void clear() {
        memberships.clear();
    }

    public void sendToSession(Session session, ServerMessage message) throws Exception {
        if (session.isOpen()) {
            session.getRemote().sendString(gson.toJson(message));
        }
    }

    public void broadcast(int gameID, ServerMessage message) {
        broadcastExcept(gameID, null, message);
    }

    public void broadcastExcept(int gameID, Session excluded, ServerMessage message) {
        for (var entry : memberships.entrySet()) {
            Session session = entry.getKey();
            Membership membership = entry.getValue();
            if (membership.gameID() != gameID || session == excluded) {
                continue;
            }
            if (!session.isOpen()) {
                memberships.remove(session, membership);
                continue;
            }
            try {
                sendToSession(session, message);
            } catch (Exception ex) {
                if (!session.isOpen()) {
                    memberships.remove(session, membership);
                }
                ex.printStackTrace();
            }
        }
    }
}