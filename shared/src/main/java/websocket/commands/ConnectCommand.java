package websocket.commands;

public class ConnectCommand extends UserGameCommand {
    private final Boolean observing;

    public ConnectCommand(String authToken, Integer gameID) {
        this(authToken, gameID, null);
    }

    public ConnectCommand(String authToken, Integer gameID, Boolean observing) {
        super(CommandType.CONNECT, authToken, gameID);
        this.observing = observing;
    }

    public boolean isObserving() {
        return Boolean.TRUE.equals(observing);
    }
}