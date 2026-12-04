package websocket;

import chess.ChessGame;
import chess.ChessMove;
import chess.ChessPosition;
import chess.InvalidMoveException;
import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import dataaccess.AuthDAO;
import dataaccess.GameDAO;
import model.AuthData;
import model.GameData;
import org.eclipse.jetty.websocket.api.Session;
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

    public void onMessage(Session session, String json) throws Exception {
        try {
            UserGameCommand command = gson.fromJson(json, UserGameCommand.class);
            if (command == null || command.getCommandType() == null) {
                throw new Exception("invalid command");
            }
            if (command.getAuthToken() == null || command.getAuthToken().isBlank()) {
                throw new Exception("unauthorized");
            }
            if (command.getGameID() == null || command.getGameID() <= 0) {
                throw new Exception("invalid game ID");
            }

            synchronized (gameDAO) {
                AuthData auth = authDAO.getAuth(command.getAuthToken());
                if (auth == null) {
                    throw new Exception("unauthorized");
                }

                GameData game = gameDAO.getGame(command.getGameID());
                if (game == null) {
                    throw new Exception("game not found");
                }

                if (command.getCommandType() == UserGameCommand.CommandType.CONNECT) {
                    handleConnect(session, gson.fromJson(json, ConnectCommand.class),
                            game, auth.username());
                    return;
                }

                var membership = connections.getMembership(session);
                if (membership == null || membership.gameID() != game.gameID()
                        || !membership.authToken().equals(command.getAuthToken())
                        || !membership.username().equals(auth.username())) {
                    throw new Exception("connect to this game first");
                }

                switch (command.getCommandType()) {
                    case MAKE_MOVE -> handleMakeMove(session, game, membership,
                            gson.fromJson(json, MakeMoveCommand.class).getMove());
                    case LEAVE -> handleLeave(session, game, membership);
                    case RESIGN -> handleResign(game, membership);
                    default -> throw new Exception("invalid command");
                }
            }
        } catch (JsonParseException ex) {
            throw new Exception("invalid command JSON", ex);
        }
    }

    public void onClose(Session session) {
        connections.removeConnection(session);
    }

    public void resetConnections() {
        connections.clear();
    }

    private void handleConnect(Session session, ConnectCommand command,
                               GameData game, String username) throws Exception {
        if (connections.getMembership(session) != null) {
            throw new Exception("this connection is already in a game");
        }

        String role = "an observer";
        if (!command.isObserving()) {
            if (username.equals(game.whiteUsername())) {
                role = "white";
            } else if (username.equals(game.blackUsername())) {
                role = "black";
            }
        }

        connections.sendToSession(session, new LoadGameMessage(game.game()));
        if (!session.isOpen()) {
            return;
        }

        connections.addConnection(session, new ConnectionManager.Membership(
                game.gameID(), command.getAuthToken(), username, role));
        connections.broadcastExcept(game.gameID(), session,
                new NotificationMessage(username + " connected as " + role));
    }

    private void handleMakeMove(Session session, GameData game,
                                ConnectionManager.Membership membership,
                                ChessMove move) throws Exception {
        ChessGame.TeamColor color = playerColor(game, membership);
        if (color == null) {
            throw new Exception("only seated players can move");
        }

        ChessGame chessGame = game.game();
        if (chessGame.isGameOver()) {
            throw new Exception("game is already over");
        }
        if (chessGame.getTeamTurn() != color) {
            throw new Exception("it's not your turn");
        }
        try {
            chessGame.makeMove(move);
        } catch (InvalidMoveException ex) {
            throw new Exception("invalid move");
        }

        String statusMessage = evaluateStatus(game, chessGame);
        gameDAO.updateGame(new GameData(game.gameID(), game.whiteUsername(),
                game.blackUsername(), game.gameName(), chessGame));

        connections.broadcast(game.gameID(), new LoadGameMessage(chessGame));

        String description = square(move.getStartPosition())
                + " to " + square(move.getEndPosition());
        if (move.getPromotionPiece() != null) {
            description += " and promoted to " + move.getPromotionPiece();
        }
        connections.broadcastExcept(game.gameID(), session,
                new NotificationMessage(membership.username() + " moved " + description));

        if (statusMessage != null) {
            connections.broadcast(game.gameID(), new NotificationMessage(statusMessage));
        }
    }

    private String evaluateStatus(GameData game, ChessGame chessGame) {
        ChessGame.TeamColor turn = chessGame.getTeamTurn();
        String player = turn == ChessGame.TeamColor.WHITE
                ? game.whiteUsername() : game.blackUsername();
        if (player == null) {
            player = turn == ChessGame.TeamColor.WHITE ? "White" : "Black";
        }

        if (chessGame.isInCheckmate(turn)) {
            chessGame.setGameOver(true);
            return player + " is in checkmate! The game is over!" +
                    "Type 'leave' to go back to main screen.";
        }
        if (chessGame.isInStalemate(turn)) {
            chessGame.setGameOver(true);
            return player + " is in stalemate. Bummer, the game's over." +
            "Type 'leave' to go back to main screen.";
        }
        return chessGame.isInCheck(turn) ? player + " is in check!" : null;
    }

    private void handleLeave(Session session, GameData game,
                             ConnectionManager.Membership membership) throws Exception {
        ChessGame.TeamColor color = playerColor(game, membership);
        if (color != null) {
            String white = color == ChessGame.TeamColor.WHITE ? null : game.whiteUsername();
            String black = color == ChessGame.TeamColor.BLACK ? null : game.blackUsername();
            gameDAO.updateGame(new GameData(game.gameID(), white, black,
                    game.gameName(), game.game()));
        }

        connections.removeConnection(session);
        connections.broadcast(game.gameID(),
                new NotificationMessage(membership.username() + " left the game"));
        session.close();
    }

    private void handleResign(GameData game,
                              ConnectionManager.Membership membership) throws Exception {
        if (playerColor(game, membership) == null) {
            throw new Exception("only seated players can resign");
        }

        ChessGame chessGame = game.game();
        if (chessGame.isGameOver()) {
            throw new Exception("game is already over");
        }

        chessGame.setGameOver(true);
        gameDAO.updateGame(new GameData(game.gameID(), game.whiteUsername(),
                game.blackUsername(), game.gameName(), chessGame));
        connections.broadcast(game.gameID(),
                new NotificationMessage(membership.username() + " resigned"));
    }

    private ChessGame.TeamColor playerColor(
            GameData game, ConnectionManager.Membership membership) {
        if ("white".equals(membership.role())
                && membership.username().equals(game.whiteUsername())) {
            return ChessGame.TeamColor.WHITE;
        }
        if ("black".equals(membership.role())
                && membership.username().equals(game.blackUsername())) {
            return ChessGame.TeamColor.BLACK;
        }
        return null;
    }

    private String square(ChessPosition position) {
        char file = (char) ('a' + position.getColumn() - 1);
        return file + String.valueOf(position.getRow());
    }
}