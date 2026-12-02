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

    private void handleConnect(Session session, ConnectCommand command)
            throws Exception {
        AuthData auth = authDAO.getAuth(command.getAuthToken());
        if (auth == null) {
            connections.sendToSession(session, new ErrorMessage("Error: unauthorized"));
            return;
        }
        GameData game = gameDAO.getGame(command.getGameID());
        if (game == null) {
            connections.sendToSession(session, new ErrorMessage("Error: game not found"));
            return;
        }
        String username = auth.username();
        connections.addConnection(game.gameID(), username, session);
        connections.sendToSession(session, new LoadGameMessage(game.game()));
        String role = determineRole(game, username);
        connections.broadcastExcept(game.gameID(), username,
                new NotificationMessage(username + " connected as " + role));
    }

    private String determineRole(GameData game, String username) {
        if (game.whiteUsername() != null &&
        game.whiteUsername().equals(username)) {
            return "white";
        }
        if (game.blackUsername() != null &&
        game.blackUsername().equals(username)) {
            return "black";
        }
        return "an observer";
    }

    public void onMessage(Session session, String message) throws Exception {
        UserGameCommand command = gson.fromJson(
                message, UserGameCommand.class);
        switch (command.getCommandType()) {
            case CONNECT ->
                handleConnect(
                        session,
                        gson.fromJson(message, ConnectCommand.class));

        }
    }

}
