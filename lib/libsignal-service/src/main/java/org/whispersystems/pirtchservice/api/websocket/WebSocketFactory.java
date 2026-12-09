package org.whispersystems.pirtchservice.api.websocket;

import org.whispersystems.pirtchservice.internal.websocket.WebSocketConnection;

public interface WebSocketFactory {
  WebSocketConnection createConnection() throws WebSocketUnavailableException;
}
