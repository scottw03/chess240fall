package client;

import chess.ChessGame;
import chess.ChessMove;
import model.AuthData;
import model.GameData;
import service.results.ListGamesResult;
import ui.BoardRenderer;
import websocket.messages.ErrorMessage;
import websocket.messages.LoadGameMessage;
import websocket.messages.NotificationMessage;
import websocket.messages.ServerMessage;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class ChessClient implements ServerMessageObserver {

    private final ServerFacade server;
    private final WebSocketCommunicator ws;
    private String authToken;
    private String username;
    private Integer currentGameID;
    private String playerColor;
    private boolean observing;
    private boolean awaitingInitialBoard;
    private boolean leaving;
    private volatile ChessGame currentGame;
    private final List<GameData> listedGames = new ArrayList<>();
    private volatile State state = State.PRELOGIN;

    public enum State {
        PRELOGIN,
        POSTLOGIN,
        GAMEPLAY
    }

    public ChessClient(ServerFacade server) throws Exception {
        this.server = server;
        this.ws = new WebSocketCommunicator(server.webSocketUrl(), this);
    }

    public State getState() {
        return state;
    }

    public String getAuthToken() {
        return authToken;
    }

    public Integer getCurrentGameID() {
        return currentGameID;
    }

    public boolean isObserving() {
        return observing;
    }

    public String getPlayerColor() {
        return playerColor;
    }

    public ChessGame getCurrentGame() {
        return currentGame;
    }

    private synchronized void handleLoadGame(LoadGameMessage message) {
        if (currentGameID == null) {
            return;
        }

        currentGame = message.getGame();
        awaitingInitialBoard = false;

        ChessGame.TeamColor perspective = "BLACK".equals(playerColor)
                ? ChessGame.TeamColor.BLACK
                : ChessGame.TeamColor.WHITE;

        BoardRenderer.drawBoard(currentGame.getBoard(), perspective);
    }

    public String register(String username, String password, String email)
            throws Exception {
        if (username == null || username.isBlank()) {
            throw new Exception("Please enter a username.");
        }
        if (password == null || password.isBlank()) {
            throw new Exception("Please enter a password.");
        }
        if (email == null || email.isBlank()) {
            throw new Exception("Please enter an email.");
        }

        AuthData auth = server.register(username, password, email);
        this.username = auth.username();
        this.authToken = auth.authToken();
        this.state = State.POSTLOGIN;
        return "Successfully registered.";
    }

    public String login(String username, String password) throws Exception {
        if (username == null || username.isBlank()) {
            throw new Exception("Please enter a username.");
        }
        if (password == null || password.isBlank()) {
            throw new Exception("Please enter a password.");
        }

        AuthData auth = server.login(username, password);
        this.username = auth.username();
        this.authToken = auth.authToken();
        this.state = State.POSTLOGIN;
        return "Successfully logged in.";
    }

    public String logout() throws Exception {
        if (state == State.GAMEPLAY) {
            throw new Exception("Leave the game before logging out.");
        }
        server.logout(authToken);
        authToken = null;
        username = null;
        listedGames.clear();
        state = State.PRELOGIN;
        return "Logged out.";
    }

    public String createGame(String gameName) throws Exception {
        if (gameName == null || gameName.isBlank()) {
            throw new Exception("Please enter a game name.");
        }

        server.createGame(gameName, authToken);
        return "Game created. Use 'list' to see available games.";
    }

    public List<GameData> listGames() throws Exception {
        ListGamesResult result = server.listGames(authToken);
        listedGames.clear();
        listedGames.addAll(result.games());
        return new ArrayList<>(result.games());
    }

    public String joinGame(String color, int gameNumber) throws Exception {
        GameData game = selectListedGame(gameNumber);

        if (color == null || color.isBlank()) {
            throw new Exception("Please choose white or black.");
        }

        String normalizedColor = color.trim().toUpperCase(Locale.ROOT);
        if (!normalizedColor.equals("WHITE") && !normalizedColor.equals("BLACK")) {
            throw new Exception("Please choose white or black.");
        }

        server.joinGame(normalizedColor, game.gameID(), authToken);
        enterGameplay(game.gameID(), normalizedColor, false);
        return "Joined game.";
    }

    public void observeGame(int gameNumber) throws Exception {
        GameData game = selectListedGame(gameNumber);
        enterGameplay(game.gameID(), null, true);
        System.out.println("Observing " + game.gameName() + ".");
    }

    private void enterGameplay(int gameID, String color, boolean observer) throws Exception {
        ws.openConnection();
        synchronized (this) {
            currentGameID = gameID;
            playerColor = color;
            observing = observer;
            currentGame = null;
            awaitingInitialBoard = true;
            leaving = false;
            state = State.GAMEPLAY;
        }

        try {
            ws.connect(authToken, gameID, observer);
        } catch (Exception ex) {
            clearGameplayState();
            try {
                ws.closeConnection();
            } catch (Exception closeError) {
                ex.addSuppressed(closeError);
            }
            throw ex;
        }
    }

    public void leaveGame() throws Exception {
        int gameID;
        synchronized (this) {
            if (currentGameID == null) {
                throw new Exception("You are not in a game.");
            }
            if (leaving) {
                throw new Exception("Already waiting to leave the game.");
            }
            gameID = currentGameID;
            leaving = true;
        }

        try {
            ws.leave(authToken, gameID);
        } catch (Exception ex) {
            synchronized (this) {
                leaving = false;
            }
            throw ex;
        }
    }

    private void handleError(ErrorMessage message) {
        boolean connectFailed;
        synchronized (this) {
            connectFailed = awaitingInitialBoard;
            leaving = false;
        }

        System.out.println(message.getErrorMessage());
        if (connectFailed) {
            try {
                ws.closeConnection();
            } catch (Exception ex) {
                clearGameplayState();
                System.err.println("Could not close the game connection.");
            }
        }
    }

    @Override
    public synchronized void disconnected() {
        if (currentGameID != null) {
            clearGameplayState();
            System.out.println("Disconnected from game. You are back in the logged-in menu.");
        }
    }

    public void makeMove(ChessMove move) throws Exception {
        int gameID = requireLoadedGame();
        if (observing) {
            throw new Exception("Observers cannot move.");
        }
        ws.makeMove(authToken, gameID, move);
    }

    public void resignGame() throws Exception {
        int gameID = requireLoadedGame();
        if (observing) {
            throw new Exception("Observers cannot resign.");
        }
        ws.resign(authToken, gameID);
    }

    private synchronized int requireLoadedGame() throws Exception {
        if (awaitingInitialBoard) {
            throw new Exception("Please wait for the game board to load.");
        }
        if (currentGameID == null) {
            throw new Exception("You are not in a game.");
        }
        if (leaving) {
            throw new Exception("Please wait for the server to finish leaving the game.");
        }
        return currentGameID;
    }

    private synchronized void clearGameplayState() {
        currentGameID = null;
        playerColor = null;
        observing = false;
        awaitingInitialBoard = false;
        currentGame = null;
        state = State.POSTLOGIN;
        leaving = false;
    }

    private void handleNotification(NotificationMessage message) {
        System.out.println(message.getMessage());
    }


    @Override
    public void notify(ServerMessage message) {
        switch (message.getServerMessageType()) {
            case LOAD_GAME -> handleLoadGame((LoadGameMessage) message);
            case NOTIFICATION -> handleNotification((NotificationMessage) message);
            case ERROR -> handleError((ErrorMessage) message);
        }
    }

    private GameData selectListedGame(int gameNumber) throws Exception {
        if (listedGames.isEmpty()) {
            throw new Exception(
                    "No games are listed. Use 'list' to check available games.");
        }

        if (gameNumber < 1 || gameNumber > listedGames.size()) {
            throw new Exception(
                    "Choose a game number between 1 and " + listedGames.size() + ".");
        }

        return listedGames.get(gameNumber - 1);
    }
}