package websocket;

import com.google.gson.Gson;
import org.eclipse.jetty.websocket.api.Session;
import websocket.messages.ServerMessage;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public class ConnectionManager {

    private final Gson gson = new Gson();
    private final Map<Integer, Map<String, Connection>>
            gameConnections = new ConcurrentHashMap<>();

    public void addConnection(int gameID,
                              String username,
                              Session session) {
        System.out.println(
                username + " connected to game " + gameID);
        gameConnections.computeIfAbsent(gameID,
                id -> new ConcurrentHashMap<>()).put(username,
                new Connection(username, session));
    }

    public void removeConnection(int gameID, String username) {
        Map<String, Connection> game = gameConnections.get(gameID);
        if (game == null) {
            return;
        }
        game.remove(username);
        if (game.isEmpty()) {
            gameConnections.remove(gameID);
        }


    }
}
