package service;

import dataaccess.AuthDAO;
import dataaccess.GameDAO;
import model.AuthData;
import model.GameData;
import chess.ChessGame;
import service.results.*;
import service.requests.*;
import java.util.Collection;

public class GameService {
    private final GameDAO gameDAO;
    private final AuthDAO authDAO;

    public GameService(GameDAO gameDAO, AuthDAO authDAO) {
        this.gameDAO = gameDAO;
        this.authDAO = authDAO;
    }
    public CreateGameResult createGame(CreateGameRequest request) throws Exception {
        //fails if there's no request made
        if (request == null) {
            throw new Exception("bad request");
        }
        //fails if you give it the wrong auth token
        AuthData auth = authDAO.getAuth(request.authToken());
        if (auth == null) {
            throw new Exception("unauthorized");
        }
        //fails if you don't give it a name
        if (request.gameName() == null || request.gameName().isBlank()) {
            throw new Exception("bad request");
        }
        //creates a game if successful
        ChessGame game = new ChessGame();
        GameData gameData = new GameData(
                0,
                null,
                null,
                request.gameName(),
                game
        );
        int gameID = gameDAO.createGame(gameData);
        return new CreateGameResult(gameID);
    }

    public ListGamesResult listGames(
            ListGamesRequest request) throws Exception {
        if (request == null) {
            throw new Exception("bad request");
        }
        AuthData auth = authDAO.getAuth(request.authToken());
        if (auth == null) {
            throw new Exception("unauthorized");
        }
        Collection<GameData> games = gameDAO.listGames();
        return new ListGamesResult(games);
    }

    public void joinGame(JoinGameRequest request) throws Exception {
        if (request == null) {
            throw new Exception("bad request");
        }
        AuthData auth = authDAO.getAuth(request.authToken());
        if (auth == null) {
            throw new Exception("unauthorized");
        }
        if (request.gameID() == null) {
            throw new Exception("bad request");
        }
        String color = request.playerColor();
        if (color == null || color.isBlank()) {
            throw new Exception("bad request");
        }
        if (!color.equals("WHITE") && !color.equals("BLACK")) {
            throw new Exception("bad request");
        }
        synchronized (gameDAO) {
            GameData game = gameDAO.getGame(request.gameID());
            if (game == null) {
                throw new Exception("bad request");
            }

            String username = auth.username();
            boolean wantsWhite = color.equals("WHITE");
            String requestedSeat = wantsWhite ? game.whiteUsername() : game.blackUsername();
            String oppositeSeat = wantsWhite ? game.blackUsername() : game.whiteUsername();

            if (username.equals(requestedSeat)) {
                return;
            }
            if (requestedSeat != null || username.equals(oppositeSeat)) {
                throw new Exception("already taken");
            }

            String white = wantsWhite ? username : game.whiteUsername();
            String black = wantsWhite ? game.blackUsername() : username;
            gameDAO.updateGame(new GameData(game.gameID(), white, black,
                    game.gameName(), game.game()));
        }
    }
}
