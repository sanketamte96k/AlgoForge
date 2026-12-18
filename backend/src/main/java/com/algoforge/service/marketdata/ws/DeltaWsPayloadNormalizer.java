package com.algoforge.service.marketdata.ws;

import com.algoforge.common.exception.MarketDataUnavailableException;
import com.algoforge.enums.StrategyTimeframe;
import com.algoforge.service.marketdata.MarketDataInstrumentCatalog;
import com.algoforge.service.marketdata.MarketDataInstrumentCatalog.ApprovedInstrumentSpec;
import com.algoforge.service.marketdata.delta.DeltaIndiaApiDtos.DeltaCandleBar;
import com.algoforge.service.marketdata.delta.DeltaIndiaApiDtos.DeltaTickerSnapshot;
import com.algoforge.service.marketdata.delta.DeltaJsonParsers;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Normalizes incoming Delta Exchange India public WebSocket JSON messages using strict
 * {@link BigDecimal} arithmetic and unit-checked UTC {@link Instant} conversions.
 */
public class DeltaWsPayloadNormalizer {

    private final ObjectMapper objectMapper;

    public DeltaWsPayloadNormalizer(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public sealed interface DeltaWsFrame permits
        DeltaWsFrame.HeartbeatFrame,
        DeltaWsFrame.SubscriptionsAckFrame,
        DeltaWsFrame.SystemStatusFrame,
        DeltaWsFrame.TickerFrame,
        DeltaWsFrame.CandleFrame,
        DeltaWsFrame.BoundedMarketEventFrame,
        DeltaWsFrame.IgnoredFrame {

        record HeartbeatFrame(Instant receivedAtUtc) implements DeltaWsFrame {
        }

        record SubscriptionsAckFrame(boolean success, String errorMessage) implements DeltaWsFrame {
        }

        record SystemStatusFrame(String event, String detail, Instant receivedAtUtc) implements DeltaWsFrame {
        }

        record TickerFrame(DeltaTickerSnapshot snapshot) implements DeltaWsFrame {
        }

        record CandleFrame(DeltaCandleBar bar, boolean closed) implements DeltaWsFrame {
        }

        record BoundedMarketEventFrame(String channelName, String canonicalSymbol, Instant exchangeTimestampUtc)
            implements DeltaWsFrame {
        }

        record IgnoredFrame(String reason) implements DeltaWsFrame {
        }
    }

    public DeltaWsFrame parse(String rawPayload, Instant receivedAtUtc) {
        if (rawPayload == null || rawPayload.isBlank()) {
            throw new MarketDataUnavailableException(
                "MARKET_DATA_INVALID_PAYLOAD",
                "Empty WebSocket payload received."
            );
        }

        final JsonNode root;
        try {
            root = objectMapper.readTree(rawPayload);
        } catch (JacksonException ex) {
            throw new MarketDataUnavailableException(
                "MARKET_DATA_INVALID_PAYLOAD",
                "Malformed JSON frame from Delta public WebSocket.",
                ex
            );
        }
        if (root == null || !root.isObject()) {
            throw new MarketDataUnavailableException(
                "MARKET_DATA_INVALID_PAYLOAD",
                "Expected JSON object frame from Delta public WebSocket."
            );
        }

        String type = DeltaJsonParsers.parseOptionalText(root, "type");
        if (type == null) {
            throw new MarketDataUnavailableException(
                "MARKET_DATA_INVALID_PAYLOAD",
                "Missing frame 'type' field in Delta WebSocket message."
            );
        }

        return switch (type) {
            case "heartbeat" -> new DeltaWsFrame.HeartbeatFrame(receivedAtUtc);
            case "subscriptions" -> parseSubscriptionAck(root);
            case "error" -> parseErrorFrame(root);
            case DeltaPublicChannelCatalog.CHANNEL_SYSTEM_STATUS -> parseSystemStatus(root, receivedAtUtc);
            case DeltaPublicChannelCatalog.CHANNEL_TICKER -> parseTicker(root, receivedAtUtc);
            case DeltaPublicChannelCatalog.CHANNEL_ALL_TRADES,
                DeltaPublicChannelCatalog.CHANNEL_OB_L1,
                DeltaPublicChannelCatalog.CHANNEL_OB_L2,
                DeltaPublicChannelCatalog.CHANNEL_OB_UPDATES -> parseBoundedMarketEvent(type, root, receivedAtUtc);
            default -> {
                if (type.startsWith("candlestick_")) {
                    yield parseCandle(type, root, receivedAtUtc);
                }
                yield new DeltaWsFrame.IgnoredFrame("Unhandled public frame type: " + type);
            }
        };
    }

    private DeltaWsFrame parseSubscriptionAck(JsonNode root) {
        JsonNode errorNode = root.get("error");
        if (errorNode != null && !errorNode.isNull() && !errorNode.isMissingNode()) {
            String message = errorNode.isValueNode() ? errorNode.asString() : errorNode.toString();
            return new DeltaWsFrame.SubscriptionsAckFrame(false, message);
        }
        JsonNode successNode = root.get("success");
        if (successNode != null && successNode.isBoolean() && !successNode.booleanValue()) {
            return new DeltaWsFrame.SubscriptionsAckFrame(false, "Subscription rejected by exchange");
        }
        return new DeltaWsFrame.SubscriptionsAckFrame(true, null);
    }

    private DeltaWsFrame parseErrorFrame(JsonNode root) {
        String message = DeltaJsonParsers.parseOptionalText(root, "message");
        if (message == null) {
            message = DeltaJsonParsers.parseOptionalText(root, "error");
        }
        return new DeltaWsFrame.SubscriptionsAckFrame(
            false,
            message != null ? message : "Exchange WebSocket error frame"
        );
    }

    private DeltaWsFrame parseSystemStatus(JsonNode root, Instant receivedAtUtc) {
        String event = DeltaJsonParsers.parseOptionalText(root, "event");
        if (event == null) {
            event = DeltaJsonParsers.parseOptionalText(root, "status");
        }
        String detail = DeltaJsonParsers.parseOptionalText(root, "message");
        if (detail == null) {
            detail = event != null ? event : "system_status update";
        }
        return new DeltaWsFrame.SystemStatusFrame(
            event != null ? event : "unknown",
            detail,
            receivedAtUtc
        );
    }

    private DeltaWsFrame parseTicker(JsonNode root, Instant receivedAtUtc) {
        String exchangeSymbol = DeltaJsonParsers.parseRequiredText(root, "symbol");
        Optional<ApprovedInstrumentSpec> specOpt = MarketDataInstrumentCatalog.findByExchangeSymbol(exchangeSymbol);
        if (specOpt.isEmpty()) {
            return new DeltaWsFrame.IgnoredFrame("Non-approved symbol ignored: " + exchangeSymbol);
        }
        ApprovedInstrumentSpec spec = specOpt.get();

        // Strictly parse exchange Unix-microseconds `timestamp`; ignore static `time` field
        Instant exchangeTimestampUtc = DeltaJsonParsers.normalizeUnixMicroseconds(root, "timestamp");
        BigDecimal lastPrice = DeltaJsonParsers.parseRequiredPositiveDecimal(root, "close");
        BigDecimal markPrice = DeltaJsonParsers.parseRequiredPositiveDecimal(root, "mark_price");
        BigDecimal spotPrice = DeltaJsonParsers.parseOptionalPositiveDecimal(root, "spot_price");
        JsonNode quotes = root.get("quotes");
        BigDecimal bestBid = DeltaJsonParsers.parseOptionalPositiveDecimal(quotes, "best_bid");
        BigDecimal bestAsk = DeltaJsonParsers.parseOptionalPositiveDecimal(quotes, "best_ask");
        BigDecimal high24h = DeltaJsonParsers.parseOptionalPositiveDecimal(root, "high");
        BigDecimal low24h = DeltaJsonParsers.parseOptionalPositiveDecimal(root, "low");
        BigDecimal change24hPct = DeltaJsonParsers.parseOptionalDecimal(root, "mark_change_24h");
        if (change24hPct == null) {
            change24hPct = DeltaJsonParsers.parseOptionalDecimal(root, "ltp_change_24h");
        }
        BigDecimal volume24h = DeltaJsonParsers.parseOptionalNonNegativeDecimal(root, "volume");
        BigDecimal turnoverUsd24h = DeltaJsonParsers.parseOptionalNonNegativeDecimal(root, "turnover_usd");
        BigDecimal openInterest = DeltaJsonParsers.parseOptionalNonNegativeDecimal(root, "oi");
        BigDecimal fundingRate = DeltaJsonParsers.parseOptionalDecimal(root, "funding_rate");

        return new DeltaWsFrame.TickerFrame(new DeltaTickerSnapshot(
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
            receivedAtUtc
        ));
    }

    private DeltaWsFrame parseCandle(String channelType, JsonNode root, Instant receivedAtUtc) {
        String resolution = channelType.substring("candlestick_".length());
        final StrategyTimeframe timeframe;
        try {
            timeframe = StrategyTimeframe.fromCode(resolution);
        } catch (IllegalArgumentException ex) {
            throw new MarketDataUnavailableException(
                "MARKET_DATA_INVALID_PAYLOAD",
                "Unsupported candlestick resolution: " + resolution
            );
        }

        String exchangeSymbol = DeltaJsonParsers.parseRequiredText(root, "symbol");
        Optional<ApprovedInstrumentSpec> specOpt = MarketDataInstrumentCatalog.findByExchangeSymbol(exchangeSymbol);
        if (specOpt.isEmpty()) {
            return new DeltaWsFrame.IgnoredFrame("Non-approved candle symbol ignored: " + exchangeSymbol);
        }
        ApprovedInstrumentSpec spec = specOpt.get();

        // Candlestick bar timestamps strictly validated in Unix seconds
        String timeField = root.has("time") ? "time" : "candle_start_time";
        Instant openTimeUtc = DeltaJsonParsers.normalizeUnixSeconds(root, timeField);
        long stepSeconds = MarketDataInstrumentCatalog.durationSeconds(timeframe);
        Instant closeTimeUtc = openTimeUtc.plusSeconds(stepSeconds);

        BigDecimal open = DeltaJsonParsers.parseRequiredPositiveDecimal(root, "open");
        BigDecimal high = DeltaJsonParsers.parseRequiredPositiveDecimal(root, "high");
        BigDecimal low = DeltaJsonParsers.parseRequiredPositiveDecimal(root, "low");
        BigDecimal close = DeltaJsonParsers.parseRequiredPositiveDecimal(root, "close");
        BigDecimal volume = DeltaJsonParsers.parseOptionalNonNegativeDecimal(root, "volume");
        if (volume == null) {
            volume = BigDecimal.ZERO;
        }
        if (high.compareTo(low) < 0
            || high.compareTo(open) < 0
            || high.compareTo(close) < 0
            || low.compareTo(open) > 0
            || low.compareTo(close) > 0) {
            throw new MarketDataUnavailableException(
                "MARKET_DATA_INVALID_PAYLOAD",
                "OHLC invariant violation in Delta WebSocket candle frame."
            );
        }

        boolean explicitClosed = root.has("is_closed") && root.get("is_closed").isBoolean()
            ? root.get("is_closed").booleanValue()
            : (root.has("closed") && root.get("closed").isBoolean()
                ? root.get("closed").booleanValue()
                : !closeTimeUtc.isAfter(receivedAtUtc));

        return new DeltaWsFrame.CandleFrame(
            new DeltaCandleBar(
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
            ),
            explicitClosed
        );
    }

    private DeltaWsFrame parseBoundedMarketEvent(String channelName, JsonNode root, Instant receivedAtUtc) {
        String exchangeSymbol = DeltaJsonParsers.parseRequiredText(root, "symbol");
        Optional<ApprovedInstrumentSpec> specOpt = MarketDataInstrumentCatalog.findByExchangeSymbol(exchangeSymbol);
        if (specOpt.isEmpty()) {
            return new DeltaWsFrame.IgnoredFrame("Non-approved symbol ignored on " + channelName);
        }
        Instant ts = root.has("timestamp")
            ? DeltaJsonParsers.normalizeUnixMicroseconds(root, "timestamp")
            : receivedAtUtc;
        return new DeltaWsFrame.BoundedMarketEventFrame(channelName, specOpt.get().canonicalSymbol(), ts);
    }
}
