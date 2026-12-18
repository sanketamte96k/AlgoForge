package com.algoforge.service.marketdata.ws;

import java.net.URI;
import java.time.Duration;

/**
 * Transport abstraction for outbound read-only public Delta Exchange India WebSocket sessions.
 */
public interface DeltaPublicWebSocketTransport {

    interface DeltaWsTransportListener {
        void onTextMessage(String payload);

        void onClosed(int statusCode, String reason);

        void onError(Throwable error);
    }

    interface WebSocketSessionHandle {
        boolean sendText(String text);

        void closeNormal(String reason);

        boolean isOpen();
    }

    WebSocketSessionHandle connect(URI uri, Duration connectTimeout, DeltaWsTransportListener listener);
}
