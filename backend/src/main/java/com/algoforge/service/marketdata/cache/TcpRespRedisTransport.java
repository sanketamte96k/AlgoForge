package com.algoforge.service.marketdata.cache;

import com.algoforge.config.MarketDataProperties;
import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Objects;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * Lightweight RESP2 TCP transport using JDK sockets with strict connect and read timeouts. Active
 * only when {@code algoforge.market-data.redis.enabled=true}.
 */
@Component
public class TcpRespRedisTransport implements RedisRespTransport {

    private final MarketDataProperties properties;

    public TcpRespRedisTransport(MarketDataProperties properties) {
        this.properties = Objects.requireNonNull(properties, "properties must not be null");
    }

    @Override
    public boolean ping() throws IOException {
        Object response = executeCommand("PING");
        return "PONG".equalsIgnoreCase(String.valueOf(response));
    }

    @Override
    public void setEx(String key, String value, long ttlSeconds) throws IOException {
        if (ttlSeconds <= 0L) {
            throw new IllegalArgumentException("ttlSeconds must be positive");
        }
        Object response = executeCommand("SET", key, value, "EX", String.valueOf(ttlSeconds));
        if (!"OK".equals(response)) {
            throw new IOException("Unexpected Redis SET response: " + response);
        }
    }

    @Override
    public Optional<String> get(String key) throws IOException {
        Object response = executeCommand("GET", key);
        if (response == null) {
            return Optional.empty();
        }
        return Optional.of(String.valueOf(response));
    }

    @Override
    public long ttlSeconds(String key) throws IOException {
        Object response = executeCommand("TTL", key);
        if (response instanceof Long ttl) {
            return ttl;
        }
        throw new IOException("Unexpected Redis TTL response: " + response);
    }

    private Object executeCommand(String... parts) throws IOException {
        MarketDataProperties.RedisProperties cfg = properties.getRedis();
        int connectMs = Math.max(100, (int) cfg.getConnectTimeout().toMillis());
        int readMs = Math.max(100, (int) cfg.getReadTimeout().toMillis());

        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(cfg.getHost(), cfg.getPort()), connectMs);
            socket.setSoTimeout(readMs);
            OutputStream out = socket.getOutputStream();
            out.write(encodeRespArray(parts));
            out.flush();

            BufferedInputStream in = new BufferedInputStream(socket.getInputStream());
            return readRespValue(in);
        }
    }

    static byte[] encodeRespArray(String... parts) {
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        writeAscii(buf, "*" + parts.length + "\r\n");
        for (String part : parts) {
            byte[] bytes = part.getBytes(StandardCharsets.UTF_8);
            writeAscii(buf, "$" + bytes.length + "\r\n");
            buf.writeBytes(bytes);
            writeAscii(buf, "\r\n");
        }
        return buf.toByteArray();
    }

    static Object readRespValue(InputStream in) throws IOException {
        int prefix = in.read();
        if (prefix == -1) {
            throw new EOFException("Unexpected EOF from Redis server");
        }
        return switch (prefix) {
            case '+' -> readLine(in);
            case '-' -> throw new IOException("Redis error response: " + readLine(in));
            case ':' -> Long.parseLong(readLine(in));
            case '$' -> {
                int length = Integer.parseInt(readLine(in));
                if (length < 0) {
                    yield null;
                }
                byte[] payload = in.readNBytes(length);
                if (payload.length != length) {
                    throw new EOFException("Truncated RESP bulk payload");
                }
                int cr = in.read();
                int lf = in.read();
                if (cr != '\r' || lf != '\n') {
                    throw new IOException("Invalid RESP bulk terminator");
                }
                yield new String(payload, StandardCharsets.UTF_8);
            }
            default -> throw new IOException("Unsupported RESP prefix byte: " + prefix);
        };
    }

    private static String readLine(InputStream in) throws IOException {
        ByteArrayOutputStream line = new ByteArrayOutputStream();
        int prev = -1;
        int cur;
        while ((cur = in.read()) != -1) {
            if (prev == '\r' && cur == '\n') {
                byte[] raw = line.toByteArray();
                return new String(raw, 0, raw.length - 1, StandardCharsets.UTF_8);
            }
            line.write(cur);
            prev = cur;
        }
        throw new EOFException("Unexpected EOF while reading RESP line");
    }

    private static void writeAscii(ByteArrayOutputStream buf, String ascii) {
        buf.writeBytes(ascii.getBytes(StandardCharsets.US_ASCII));
    }
}
