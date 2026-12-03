package client;

import chess.ChessMove;
import com.google.gson.Gson;
import jakarta.websocket.*;
import websocket.commands.*;
import websocket.messages.*;
import java.net.URI;

@ClientEndpoint
public class WebSocketCommunicator {
    private final Gson gson = new Gson();
    private Session session;
    private final ServerMessageObserver observer;
    private final String wsUrl;

    public WebSocketCommunicator(String wsUrl, ServerMessageObserver observer) throws Exception {
        this.wsUrl = wsUrl;
        this.observer = observer;
    }

    public void openConnection() throws Exception {
        if (session != null && session.isOpen()) {
            return;
        }

        WebSocketContainer container = ContainerProvider.getWebSocketContainer();
        container.connectToServer(this, URI.create(wsUrl));
    }


}
