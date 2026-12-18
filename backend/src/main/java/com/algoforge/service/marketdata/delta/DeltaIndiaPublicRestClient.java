package com.algoforge.service.marketdata.delta;

import com.algoforge.common.exception.BusinessRuleViolationException;
import com.algoforge.common.exception.MarketDataUnavailableException;
import com.algoforge.config.MarketDataProperties;
import com.algoforge.enums.StrategyTimeframe;
import com.algoforge.service.marketdata.MarketDataInstrumentCatalog;
import com.algoforge.service.marketdata.MarketDataInstrumentCatalog.ApprovedInstrumentSpec;
import com.algoforge.service.marketdata.delta.DeltaIndiaApiDtos.DeltaCandleBar;
import com.algoforge.service.marketdata.delta.DeltaIndiaApiDtos.DeltaCandleBatchResult;
import com.algoforge.service.marketdata.delta.DeltaIndiaApiDtos.DeltaProductSnapshot;
import com.algoforge.service.marketdata.delta.DeltaIndiaApiDtos.DeltaTickerSnapshot;
import java.math.BigDecimal;
import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriComponentsBuilder;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Strictly read-only public REST adapter for Delta Exchange India ({@code /v2/products},
 * {@code /v2/tickers/{symbol}}, {@code /v2/history/candles}).
 *
 * <p>Never transmits API keys, signatures, private endpoints, or trading/order requests. Fails
 * closed whenever {@code algoforge.market-data.delta-india.enabled=false}.
 */
@Component
public class DeltaIndiaPublicRestClient {

    private static final Logger log = LoggerFactory.getLogger(DeltaIndiaPublicRestClient.class);

    public static final int MAX_CANDLES_PER_REST_CALL = 4000;
    private static final long NANOS_PER_MILLI = 1_000_000L;

    private final MarketDataProperties properties;
    private final RestClient restClient;
    private final ObjectMapper objectMapper;
    private final Object rateLimitLock = new Object();
    private long nextAllowedRequestNanos = 0L;

    public DeltaIndiaPublicRestClient(
        MarketDataProperties properties,
        @Qualifier("deltaIndiaPublicRestClient") RestClient restClient,
        ObjectMapper objectMapper
    ) {
        this.properties = Objects.requireNonNull(properties, "properties must not be null");
        this.restClient = Objects.requireNonNull(restClient, "restClient must not be null");
        this.objectMapper = Objects.requireNonNull(objectMapper, "objectMapper must not be null");
    }

    /**
     * Fetches public product specifications from {@code GET /v2/products} and returns ONLY entries
     * matching AlgoForge's approved BTC/ETH/PAXG instrument allow-list.
     */
    public List<DeltaProductSnapshot> fetchApprovedProducts() {
        ensureEnabled();
        URI uri = UriComponentsBuilder.fromUri(validatedBaseUri())
            .path("/v2/products")
            .build(true)
            .toUri();
        JsonNode root = executePublicGet(uri, "/v2/products");
        JsonNode result = extractSuccessResult(root, "/v2/products");
        if (!result.isArray()) {
            throw new MarketDataUnavailableException(
                "MARKET_DATA_INVALID_PAYLOAD",
                "Expected array result from Delta Exchange /v2/products."
            );
        }

        List<DeltaProductSnapshot> approved = new ArrayList<>();
        for (JsonNode item : result) {
            String symbol = DeltaJsonParsers.parseOptionalText(item, "symbol");
            long productId = DeltaJsonParsers.parseRequiredLong(item, "id");
            boolean matchesApproved = MarketDataInstrumentCatalog.findByDeltaProductId(productId).isPresent()
                || MarketDataInstrumentCatalog.findByExchangeSymbol(symbol).isPresent();
            if (!matchesApproved) {
                continue;
            }
            approved.add(parseProductSnapshot(item, productId, symbol));
        }
        return approved;
    }

    /**
     * Fetches the live public ticker snapshot from {@code GET /v2/tickers/{exchangeSymbol}} for an
     * allow-listed canonical symbol ({@code BTC}, {@code ETH}, or {@code PAXG}).
     */
    public DeltaTickerSnapshot fetchTicker(String canonicalSymbol) {
        ensureEnabled();
        ApprovedInstrumentSpec spec = MarketDataInstrumentCatalog.requireApprovedSymbol(canonicalSymbol);
        URI uri = UriComponentsBuilder.fromUri(validatedBaseUri())
            .path("/v2/tickers/{symbol}")
            .buildAndExpand(spec.exchangeSymbol())
            .toUri();

        JsonNode root = executePublicGet(uri, "/v2/tickers/" + spec.exchangeSymbol());
        JsonNode result = extractSuccessResult(root, "/v2/tickers");
        if (!result.isObject()) {
            throw new MarketDataUnavailableException(
                "MARKET_DATA_INVALID_PAYLOAD",
                "Expected object result from Delta Exchange ticker endpoint."
            );
        }

        String returnedSymbol = DeltaJsonParsers.parseRequiredText(result, "symbol");
        if (!spec.exchangeSymbol().equalsIgnoreCase(returnedSymbol)) {
            throw new MarketDataUnavailableException(
                "MARKET_DATA_SYMBOL_MISMATCH",
                "Ticker response symbol mismatch for " + spec.canonicalSymbol() + "."
            );
        }

        Instant exchangeTimestampUtc = DeltaJsonParsers.normalizeUnixMicroseconds(result, "timestamp");
        BigDecimal lastPrice = DeltaJsonParsers.parseRequiredPositiveDecimal(result, "close");
        BigDecimal markPrice = DeltaJsonParsers.parseRequiredPositiveDecimal(result, "mark_price");
        BigDecimal spotPrice = DeltaJsonParsers.parseOptionalPositiveDecimal(result, "spot_price");
        JsonNode quotes = result.get("quotes");
        BigDecimal bestBid = DeltaJsonParsers.parseOptionalPositiveDecimal(quotes, "best_bid");
        BigDecimal bestAsk = DeltaJsonParsers.parseOptionalPositiveDecimal(quotes, "best_ask");
        BigDecimal high24h = DeltaJsonParsers.parseOptionalPositiveDecimal(result, "high");
        BigDecimal low24h = DeltaJsonParsers.parseOptionalPositiveDecimal(result, "low");
        BigDecimal change24hPct = DeltaJsonParsers.parseOptionalDecimal(result, "mark_change_24h");
        if (change24hPct == null) {
            change24hPct = DeltaJsonParsers.parseOptionalDecimal(result, "ltp_change_24h");
        }
        BigDecimal volume24h = DeltaJsonParsers.parseOptionalNonNegativeDecimal(result, "volume");
        BigDecimal turnoverUsd24h = DeltaJsonParsers.parseOptionalNonNegativeDecimal(result, "turnover_usd");
        BigDecimal openInterest = DeltaJsonParsers.parseOptionalNonNegativeDecimal(result, "oi");
        BigDecimal fundingRate = DeltaJsonParsers.parseOptionalDecimal(result, "funding_rate");

        return new DeltaTickerSnapshot(
            spec.canonicalSymbol(),
            spec.exchangeSymbol(),
            spec.quoteCurrency(),
            lastPrice,
            markPrice,
            spotPrice,
            bestBid,
            bestAsk,
            high24h,
            low24h,
            change24hPct,
            volume24h,
            turnoverUsd24h,
            openInterest,
            fundingRate,
            exchangeTimestampUtc,
            Instant.now()
        );
    }

    /**
     * Fetches public historical OHLCV candles from {@code GET /v2/history/candles} for an
     * allow-listed canonical symbol and UTC time range bounded to at most
     * {@value #MAX_CANDLES_PER_REST_CALL} expected bars. Results are normalized to ascending
     * {@code openTimeUtc}.
     */
    public List<DeltaCandleBar> fetchHistoricalCandles(
        String canonicalSymbol,
        StrategyTimeframe timeframe,
        Instant fromUtc,
        Instant toUtc
    ) {
        ensureEnabled();
        ApprovedInstrumentSpec spec = MarketDataInstrumentCatalog.requireApprovedSymbol(canonicalSymbol);
        if (timeframe == null) {
            throw new BusinessRuleViolationException("INVALID_TIMEFRAME", "Timeframe must not be null.");
        }
        if (fromUtc == null || toUtc == null || !fromUtc.isBefore(toUtc)) {
            throw new BusinessRuleViolationException(
                "INVALID_TIME_RANGE",
                "fromUtc and toUtc are required and fromUtc must be strictly before toUtc."
            );
        }
        long stepSeconds = MarketDataInstrumentCatalog.durationSeconds(timeframe);
        long spanSeconds = Duration.between(fromUtc, toUtc).getSeconds();
        if (spanSeconds / stepSeconds > MAX_CANDLES_PER_REST_CALL) {
            throw new BusinessRuleViolationException(
                "CANDLE_RANGE_TOO_LARGE",
                "Requested candle window exceeds maximum " + MAX_CANDLES_PER_REST_CALL + " bars per query."
            );
        }

        URI uri = UriComponentsBuilder.fromUri(validatedBaseUri())
            .path("/v2/history/candles")
            .queryParam("symbol", spec.exchangeSymbol())
            .queryParam("resolution", timeframe.getCode())
            .queryParam("start", fromUtc.getEpochSecond())
            .queryParam("end", toUtc.getEpochSecond())
            .build(true)
            .toUri();

        JsonNode root = executePublicGet(uri, "/v2/history/candles");
        JsonNode result = extractSuccessResult(root, "/v2/history/candles");
        if (!result.isArray()) {
            throw new MarketDataUnavailableException(
                "MARKET_DATA_INVALID_PAYLOAD",
                "Expected array result from Delta Exchange historical candles endpoint."
            );
        }

        List<DeltaCandleBar> bars = new ArrayList<>(result.size());
        for (JsonNode item : result) {
            bars.add(parseCandleBar(spec, timeframe, stepSeconds, item));
        }

        bars.sort(Comparator.comparing(DeltaCandleBar::openTimeUtc));
        return List.copyOf(bars);
    }

    /**
     * Fetches a bounded historical candle page ({@code <= 4,000} bars) via public {@code GET
     * /v2/history/candles}, normalizing timestamps to UTC epoch seconds, validating alignment and
     * window boundaries per bar, and separating valid candles from rejected malformed items instead
     * of aborting an entire backfill batch when one upstream row is corrupt.
     */
    public DeltaCandleBatchResult fetchHistoricalCandleBatch(
        String canonicalSymbol,
        StrategyTimeframe timeframe,
        Instant fromUtc,
        Instant toUtc
    ) {
        ensureEnabled();
        ApprovedInstrumentSpec spec = MarketDataInstrumentCatalog.requireApprovedSymbol(canonicalSymbol);
        if (timeframe == null) {
            throw new BusinessRuleViolationException("INVALID_TIMEFRAME", "Timeframe must not be null.");
        }
        if (fromUtc == null || toUtc == null || !fromUtc.isBefore(toUtc)) {
            throw new BusinessRuleViolationException(
                "INVALID_TIME_RANGE",
                "fromUtc and toUtc are required and fromUtc must be strictly before toUtc."
            );
        }
        long stepSeconds = MarketDataInstrumentCatalog.durationSeconds(timeframe);
        long spanSeconds = Duration.between(fromUtc, toUtc).getSeconds();
        if (spanSeconds / stepSeconds > MAX_CANDLES_PER_REST_CALL) {
            throw new BusinessRuleViolationException(
                "CANDLE_RANGE_TOO_LARGE",
                "Requested candle window exceeds maximum " + MAX_CANDLES_PER_REST_CALL + " bars per query."
            );
        }

        URI uri = UriComponentsBuilder.fromUri(validatedBaseUri())
            .path("/v2/history/candles")
            .queryParam("symbol", spec.exchangeSymbol())
            .queryParam("resolution", timeframe.getCode())
            .queryParam("start", fromUtc.getEpochSecond())
            .queryParam("end", toUtc.getEpochSecond())
            .build(true)
            .toUri();

        JsonNode root = executePublicGet(uri, "/v2/history/candles");
        JsonNode result = extractSuccessResult(root, "/v2/history/candles");
        if (!result.isArray()) {
            throw new MarketDataUnavailableException(
                "MARKET_DATA_INVALID_PAYLOAD",
                "Expected array result from Delta Exchange historical candles endpoint."
            );
        }

        if (result.isEmpty()) {
            return new DeltaCandleBatchResult(List.of(), 0, 0, true, List.of());
        }

        List<DeltaCandleBar> validBars = new ArrayList<>(result.size());
        List<String> rejectionReasons = new ArrayList<>();
        int rejectedCount = 0;

        for (JsonNode item : result) {
            try {
                DeltaCandleBar bar = parseCandleBar(spec, timeframe, stepSeconds, item);
                if (bar.openTimeUtc().getEpochSecond() % stepSeconds != 0) {
                    throw new MarketDataUnavailableException(
                        "MARKET_DATA_UNALIGNED_CANDLE",
                        "Candle openTimeUtc " + bar.openTimeUtc() + " is misaligned for timeframe " + timeframe.getCode() + "."
                    );
                }
                if (bar.openTimeUtc().isBefore(fromUtc) || !bar.openTimeUtc().isBefore(toUtc)) {
                    throw new MarketDataUnavailableException(
                        "MARKET_DATA_OUT_OF_WINDOW_CANDLE",
                        "Candle openTimeUtc " + bar.openTimeUtc() + " falls outside requested window ["
                            + fromUtc + ", " + toUtc + ")."
                    );
                }
                validBars.add(bar);
            } catch (MarketDataUnavailableException ex) {
                rejectedCount++;
                if (rejectionReasons.size() < 20) {
                    rejectionReasons.add(ex.getErrorCode() + ": " + ex.getMessage());
                }
            }
        }

        validBars.sort(Comparator.comparing(DeltaCandleBar::openTimeUtc));
        return new DeltaCandleBatchResult(
            List.copyOf(validBars),
            result.size(),
            rejectedCount,
            false,
            List.copyOf(rejectionReasons)
        );
    }

    private static DeltaCandleBar parseCandleBar(
        ApprovedInstrumentSpec spec,
        StrategyTimeframe timeframe,
        long stepSeconds,
        JsonNode item
    ) {
        if (item == null || !item.isObject()) {
            throw new MarketDataUnavailableException(
                "MARKET_DATA_INVALID_PAYLOAD",
                "Expected object element in Delta Exchange historical candles array."
            );
        }
        Instant openTimeUtc = DeltaJsonParsers.normalizeUnixSeconds(item, "time");
        Instant closeTimeUtc = openTimeUtc.plusSeconds(stepSeconds);
        BigDecimal open = DeltaJsonParsers.parseRequiredPositiveDecimal(item, "open");
        BigDecimal high = DeltaJsonParsers.parseRequiredPositiveDecimal(item, "high");
        BigDecimal low = DeltaJsonParsers.parseRequiredPositiveDecimal(item, "low");
        BigDecimal close = DeltaJsonParsers.parseRequiredPositiveDecimal(item, "close");
        BigDecimal volume = DeltaJsonParsers.parseOptionalNonNegativeDecimal(item, "volume");
        if (volume == null) {
            volume = BigDecimal.ZERO;
        }
        validateOhlcInvariants(open, high, low, close);
        return new DeltaCandleBar(
            spec.canonicalSymbol(),
            spec.exchangeSymbol(),
            timeframe,
            openTimeUtc,
            closeTimeUtc,
            open,
            high,
            low,
            close,
            volume
        );
    }

    private DeltaProductSnapshot parseProductSnapshot(JsonNode item, long productId, String exchangeSymbol) {
        if (exchangeSymbol == null) {
            throw new MarketDataUnavailableException(
                "MARKET_DATA_INVALID_PAYLOAD",
                "Missing symbol for Delta Exchange product ID " + productId + "."
            );
        }
        String contractType = DeltaJsonParsers.parseRequiredText(item, "contract_type");
        String state = DeltaJsonParsers.parseRequiredText(item, "state");
        String tradingStatus = DeltaJsonParsers.parseRequiredText(item, "trading_status");
        JsonNode quotingAsset = item.get("quoting_asset");
        JsonNode settlingAsset = item.get("settling_asset");
        String quotingCurrency = DeltaJsonParsers.parseRequiredText(quotingAsset, "symbol");
        String settlingCurrency = DeltaJsonParsers.parseRequiredText(settlingAsset, "symbol");
        BigDecimal tickSize = DeltaJsonParsers.parseRequiredPositiveDecimal(item, "tick_size");
        BigDecimal contractValue = DeltaJsonParsers.parseRequiredPositiveDecimal(item, "contract_value");
        BigDecimal initialMarginPct = DeltaJsonParsers.parseOptionalPositiveDecimal(item, "initial_margin");
        BigDecimal maintenanceMarginPct = DeltaJsonParsers.parseOptionalPositiveDecimal(item, "maintenance_margin");
        BigDecimal maxLeverage = DeltaJsonParsers.parseOptionalPositiveDecimal(item, "default_leverage");
        return new DeltaProductSnapshot(
            productId,
            exchangeSymbol,
            contractType,
            state,
            tradingStatus,
            quotingCurrency,
            settlingCurrency,
            tickSize,
            contractValue,
            initialMarginPct,
            maintenanceMarginPct,
            maxLeverage
        );
    }

    private static void validateOhlcInvariants(
        BigDecimal open,
        BigDecimal high,
        BigDecimal low,
        BigDecimal close
    ) {
        if (high.compareTo(low) < 0
            || high.compareTo(open) < 0
            || high.compareTo(close) < 0
            || low.compareTo(open) > 0
            || low.compareTo(close) > 0) {
            throw new MarketDataUnavailableException(
                "MARKET_DATA_INVALID_PAYLOAD",
                "OHLC invariant violation in Delta Exchange historical candle payload."
            );
        }
    }

    private JsonNode executePublicGet(URI uri, String endpointLabel) {
        MarketDataProperties.DeltaIndiaProperties cfg = properties.getDeltaIndia();
        int maxAttempts = Math.max(1, cfg.getMaxRetries() + 1);
        long backoffMs = Math.max(0L, cfg.getInitialBackoff().toMillis());

        for (int attempt = 0; attempt < maxAttempts; attempt++) {
            throttleToRateBudget(cfg.getMinRequestIntervalMs());
            try {
                String body = restClient.get()
                    .uri(uri)
                    .header(HttpHeaders.ACCEPT, MediaType.APPLICATION_JSON_VALUE)
                    .retrieve()
                    .body(String.class);
                if (body == null || body.isBlank()) {
                    throw new MarketDataUnavailableException(
                        "MARKET_DATA_INVALID_PAYLOAD",
                        "Empty response body from Delta Exchange " + endpointLabel + "."
                    );
                }
                return objectMapper.readTree(body);
            } catch (HttpClientErrorException ex) {
                if (ex.getStatusCode() == HttpStatus.TOO_MANY_REQUESTS) {
                    log.warn("Delta Exchange public REST rate-limited on {}", endpointLabel);
                    throw new MarketDataUnavailableException(
                        HttpStatus.SERVICE_UNAVAILABLE,
                        "MARKET_DATA_RATE_LIMITED",
                        "Delta Exchange public market-data rate limit reached."
                    );
                }
                log.warn("Delta Exchange public REST rejected request on {} with status {}", endpointLabel, ex.getStatusCode().value());
                throw new MarketDataUnavailableException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "MARKET_DATA_UPSTREAM_REJECTED",
                    "Delta Exchange public endpoint rejected the request."
                );
            } catch (HttpServerErrorException | ResourceAccessException ex) {
                if (attempt + 1 < maxAttempts) {
                    sleepBackoff(backoffMs * (attempt + 1));
                    continue;
                }
                log.warn("Delta Exchange public REST unavailable on {} after {} attempt(s): {}",
                    endpointLabel, maxAttempts, ex.getClass().getSimpleName());
                throw new MarketDataUnavailableException(
                    "MARKET_DATA_UPSTREAM_UNAVAILABLE",
                    "Delta Exchange public market-data service is temporarily unavailable.",
                    ex
                );
            } catch (JacksonException ex) {
                log.warn("Malformed JSON returned from Delta Exchange {}", endpointLabel);
                throw new MarketDataUnavailableException(
                    "MARKET_DATA_INVALID_PAYLOAD",
                    "Malformed JSON payload returned by Delta Exchange public API.",
                    ex
                );
            }
        }
        throw new MarketDataUnavailableException(
            "MARKET_DATA_UPSTREAM_UNAVAILABLE",
            "Delta Exchange public market-data request failed."
        );
    }

    private static JsonNode extractSuccessResult(JsonNode root, String endpointLabel) {
        if (root == null || !root.isObject()) {
            throw new MarketDataUnavailableException(
                "MARKET_DATA_INVALID_PAYLOAD",
                "Expected JSON object envelope from Delta Exchange " + endpointLabel + "."
            );
        }
        JsonNode successNode = root.get("success");
        if (successNode == null || !successNode.isBoolean() || !successNode.booleanValue()) {
            throw new MarketDataUnavailableException(
                "MARKET_DATA_UPSTREAM_ERROR",
                "Delta Exchange public API reported unsuccessful status for " + endpointLabel + "."
            );
        }
        JsonNode result = root.get("result");
        if (result == null || result.isNull() || result.isMissingNode()) {
            throw new MarketDataUnavailableException(
                "MARKET_DATA_INVALID_PAYLOAD",
                "Missing 'result' node in Delta Exchange " + endpointLabel + " response."
            );
        }
        return result;
    }

    private void ensureEnabled() {
        if (!properties.getDeltaIndia().isEnabled()) {
            throw new MarketDataUnavailableException(
                HttpStatus.SERVICE_UNAVAILABLE,
                "MARKET_DATA_DISABLED",
                "Delta Exchange India read-only market-data integration is currently disabled."
            );
        }
    }

    private URI validatedBaseUri() {
        String rawUrl = properties.getDeltaIndia().getRestBaseUrl();
        if (rawUrl == null || rawUrl.isBlank()) {
            throw new MarketDataUnavailableException(
                "MARKET_DATA_MISCONFIGURED",
                "Delta Exchange India REST base URL is not configured."
            );
        }
        URI uri;
        try {
            uri = URI.create(rawUrl.trim());
        } catch (IllegalArgumentException ex) {
            throw new MarketDataUnavailableException(
                "MARKET_DATA_MISCONFIGURED",
                "Delta Exchange India REST base URL is invalid."
            );
        }
        String scheme = uri.getScheme();
        String host = uri.getHost();
        boolean isLoopback = "localhost".equalsIgnoreCase(host) || "127.0.0.1".equals(host);
        if (!"https".equalsIgnoreCase(scheme) && !("http".equalsIgnoreCase(scheme) && isLoopback)) {
            throw new MarketDataUnavailableException(
                "MARKET_DATA_MISCONFIGURED",
                "Delta Exchange India REST base URL must use HTTPS."
            );
        }
        return uri;
    }

    private void throttleToRateBudget(int minIntervalMs) {
        if (minIntervalMs <= 0) {
            return;
        }
        long intervalNanos = minIntervalMs * NANOS_PER_MILLI;
        long sleepNanos;
        synchronized (rateLimitLock) {
            long now = System.nanoTime();
            if (now < nextAllowedRequestNanos) {
                sleepNanos = nextAllowedRequestNanos - now;
                nextAllowedRequestNanos = nextAllowedRequestNanos + intervalNanos;
            } else {
                sleepNanos = 0L;
                nextAllowedRequestNanos = now + intervalNanos;
            }
        }
        if (sleepNanos > 0L) {
            try {
                Thread.sleep(sleepNanos / NANOS_PER_MILLI, (int) (sleepNanos % NANOS_PER_MILLI));
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                throw new MarketDataUnavailableException(
                    "MARKET_DATA_INTERRUPTED",
                    "Interrupted while waiting for market-data rate budget."
                );
            }
        }
    }

    private static void sleepBackoff(long millis) {
        if (millis <= 0L) {
            return;
        }
        try {
            Thread.sleep(millis);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new MarketDataUnavailableException(
                "MARKET_DATA_INTERRUPTED",
                "Interrupted during market-data retry backoff."
            );
        }
    }
}
