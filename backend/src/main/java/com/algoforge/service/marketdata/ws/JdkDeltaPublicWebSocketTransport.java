package com.algoforge.service.marketdata.ws;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.time.Duration;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.springframework.stereotype.Component;

/**
 * Production JDK {@link WebSocket} transport connecting strictly to public market-data URLs with
 * zero authentication headers or exchange credentials.
 */
@Component
public class JdkDeltaPublicWebSocketTransport implements DeltaPublicWebSocketTransport {

    private static final int MAX_FRAME_BUFFER_CHARS = 262_144;

    @Override
    public WebSocketSessionHandle connect(
        URI uri,
        Duration connectTimeout,
        DeltaWsTransportListener listener
    ) {
        HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(connectTimeout)
            .build();
        AtomicBoolean openFlag = new AtomicBoolean(true);
        StringBuilder frameBuffer = new StringBuilder();

        WebSocket.Listener jdkListener = new WebSocket.Listener() {
            @Override
            public CompletionStage<?> onText(WebSocket webSocket, CharSequence data, boolean last) {
                if (frameBuffer.length() + data.length() > MAX_FRAME_BUFFER_CHARS) {
                    frameBuffer.setLength(0);
                    openFlag.set(false);
                    listener.onError(new IllegalStateException("WebSocket frame exceeded bounded 256KB limit"));
                    webSocket.abort();
                    return null;
                }
                frameBuffer.append(data);
                if (last) {
                    String payload = frameBuffer.toString();
                    frameBuffer.setLength(0);
                    listener.onTextMessage(payload);
                }
                webSocket.request(1);
                return null;
            }

            @Override
            public CompletionStage<?> onClose(WebSocket webSocket, int statusCode, String reason) {
                openFlag.set(false);
                listener.onClosed(statusCode, reason);
                return null;
            }

            @Override
            public void onError(WebSocket webSocket, Throwable error) {
                openFlag.set(false);
                listener.onError(error);
            }
        };

        try {
            WebSocket ws = httpClient.newWebSocketBuilder()
                .connectTimeout(connectTimeout)
                .buildAsync(uri, jdkListener)
                .get(connectTimeout.toMillis() + 1000L, TimeUnit.MILLISECONDS);
            ws.request(1);
            return new WebSocketSessionHandle() {
                @Override
                public boolean sendText(String text) {
                    if (!openFlag.get() || ws.isOutputClosed()) {
                        return false;
                    }
                    try {
                        ws.sendText(text, true).get(3, TimeUnit.SECONDS);
                        return true;
                    } catch (Exception ex) {
                        openFlag.set(false);
                        return false;
                    }
                }

                @Override
                public void closeNormal(String reason) {
                    openFlag.set(false);
                    try {
                        ws.sendClose(WebSocket.NORMAL_CLOSURE, reason == null ? "shutdown" : reason);
                    } catch (Exception ignored) {
                        ws.abort();
                    }
                }

                @Override
                public boolean isOpen() {
                    return openFlag.get() && !ws.isInputClosed() && !ws.isOutputClosed();
                }
            };
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while connecting Delta public WebSocket", ex);
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to connect Delta public WebSocket: " + ex.getMessage(), ex);
        }
    }
}
