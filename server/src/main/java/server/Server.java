package server;

import com.google.gson.Gson;
import dataaccess.*;
import dataaccess.sql.SQLAuthDAO;
import dataaccess.sql.SQLGameDAO;
import dataaccess.sql.SQLUserDAO;
import io.javalin.*;
import handler.*;
import service.*;
import service.results.ErrorResponse;
import websocket.GameWebSocketHandler;
import websocket.messages.ErrorMessage;

public class Server {

    //initialize javalin and gson
    private final Javalin javalin;
    private final Gson gson = new Gson();

    public Server() {
        //configure javalin
        javalin = Javalin.create(config -> {
                config.staticFiles.add("web");});

        //create data access objects using SQL DAO classes
        UserDAO userDAO;
        AuthDAO authDAO;
        GameDAO gameDAO;
        try {
            userDAO = new SQLUserDAO();
            authDAO = new SQLAuthDAO();
            gameDAO = new SQLGameDAO();
        } catch (DataAccessException e) {
            throw new RuntimeException(e);
        }

        GameWebSocketHandler wsHandler = new GameWebSocketHandler(gameDAO, authDAO);
        //pass created objects into service classes
        UserService userService = new UserService(userDAO, authDAO);
        GameService gameService = new GameService(gameDAO, authDAO);
        ClearService clearService = new ClearService(userDAO, authDAO, gameDAO);

        //pass the initialized services into the handlers
        UserHandler userHandler = new UserHandler(userService);
        GameHandler gameHandler = new GameHandler(gameService);
        ClearHandler clearHandler = new ClearHandler(clearService);

        // register endpoints and exceptions using handlers names
        //endpoints
        javalin.delete("/db", clearHandler::clear);
        javalin.post("/user", userHandler::register);
        javalin.post("/session", userHandler::login);
        javalin.delete("/db", ctx -> {
            synchronized (gameDAO) {
                clearHandler.clear(ctx);
                if (ctx.status().getCode() < 400) {
                    wsHandler.resetConnections();
                }
            }
        });
        javalin.get("/game", gameHandler::listGames);
        javalin.post("/game", gameHandler::createGame);
        javalin.put("/game", gameHandler::joinGame);
        // websocket
        javalin.ws("/ws", ws -> {
            ws.onConnect(ctx -> {
                ctx.enableAutomaticPings();
                System.out.println("WebSocket connected");
            });
            ws.onClose(ctx -> wsHandler.onClose(ctx.session));
            ws.onError(ctx -> {
            System.out.println("WEBSOCKET ERROR");
            if (ctx.error() != null) {
            ctx.error().printStackTrace();
            }});
            ws.onMessage(ctx -> {
            try {
            wsHandler.onMessage(ctx.session, ctx.message());
            } catch (Exception ex) {
                ex.printStackTrace();
                ctx.send(gson.toJson(new ErrorMessage(
                        "Error: " + ex.getMessage())));
            }
            });
        });
        //exceptions
        javalin.exception(Exception.class, (ex, ctx) -> {
            String message = ex.getMessage();
            if ("bad request".equals(message)) {
                ctx.status(400);
            }
            else if ("unauthorized".equals(message)) {
                ctx.status(401);
            }
            else if ("already taken".equals(message)) {
                ctx.status(403);
            }
            else {
                ex.printStackTrace();
                ctx.status(500);
                message = "internal server error";
            }
            ctx.contentType("application/json");
            ctx.result(gson.toJson(new ErrorResponse("Error: " + message)));
        });
    }

    public int run(int desiredPort) {
        javalin.start(desiredPort);
        return javalin.port();
    }

    public void stop() {
        javalin.stop();
    }
}
