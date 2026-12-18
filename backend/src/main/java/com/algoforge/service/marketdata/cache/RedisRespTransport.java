package com.algoforge.service.marketdata.cache;

import java.io.IOException;
import java.util.Optional;

/**
 * Minimal RESP2 transport abstraction for optional hot market-data snapshot caching. Decoupled so
 * automated tests verify serialization, TTL, atomic replacement, and degraded fallback
 * deterministically without requiring a Docker Redis daemon.
 */
public interface RedisRespTransport {

    boolean ping() throws IOException;

    void setEx(String key, String value, long ttlSeconds) throws IOException;

    Optional<String> get(String key) throws IOException;

    long ttlSeconds(String key) throws IOException;
}
