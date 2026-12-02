package websocket;

import chess.*;
import org.eclipse.jetty.websocket.api.Session;
import com.google.gson.Gson;
import dataaccess.*;
import model.*;
import websocket.commands.*;
import websocket.messages.*;

public class GameWebSocketHandler {
    private final Gson gson = new Gson();
    private final GameDAO gameDAO;
    private final AuthDAO authDAO;
    private final ConnectionManager connections = new ConnectionManager();

    public GameWebSocketHandler(GameDAO gameDAO, AuthDAO authDAO) {
        this.gameDAO = gameDAO;
        this.authDAO = authDAO;
    }

    private AuthData authenticate(String authToken) throws Exception {
        AuthData auth = authDAO.getAuth(authToken);
        if (auth == null) {
            throw new Exception("error: unauthorized");
        }
        return auth;
    }



}
