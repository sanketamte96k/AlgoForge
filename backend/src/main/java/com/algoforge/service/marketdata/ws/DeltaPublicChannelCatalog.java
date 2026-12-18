package com.algoforge.service.marketdata.ws;

import com.algoforge.common.exception.BusinessRuleViolationException;
import com.algoforge.enums.StrategyTimeframe;
import com.algoforge.service.marketdata.MarketDataInstrumentCatalog;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Enforces official Delta Exchange India public WebSocket channels ONLY (excluding legacy removed
 * order-book channels {@code l1_orderbook}, {@code l2_orderbook}, {@code l2_updates} and excluding
 * all private authenticated channels).
 */
public final class DeltaPublicChannelCatalog {

    public static final String CHANNEL_TICKER = "v2/ticker";
    public static final String CHANNEL_SYSTEM_STATUS = "system_status";
    public static final String CHANNEL_ALL_TRADES = "all_trades";
    public static final String CHANNEL_OB_L1 = "ob_l1";
    public static final String CHANNEL_OB_L2 = "ob_l2";
    public static final String CHANNEL_OB_UPDATES = "ob_updates";

    private static final Set<String> REMOVED_LEGACY_CHANNELS = Set.of(
        "l1_orderbook",
        "l2_orderbook",
        "l2_updates"
    );

    private static final Set<String> PRIVATE_OR_TRADING_CHANNELS = Set.of(
        "orders",
        "positions",
        "margins",
        "v2/user_trades",
        "user_trades",
        "auth"
    );

    private DeltaPublicChannelCatalog() {
    }

    public static void validatePublicChannelName(String channelName) {
        if (channelName == null || channelName.isBlank()) {
            throw new BusinessRuleViolationException(
                "INVALID_WS_CHANNEL",
                "WebSocket channel name must not be blank."
            );
        }
        String normalized = channelName.trim();
        if (REMOVED_LEGACY_CHANNELS.contains(normalized)) {
            throw new BusinessRuleViolationException(
                "LEGACY_WS_CHANNEL_REJECTED",
                "Legacy Delta WebSocket channel '" + normalized + "' was removed and is forbidden."
            );
        }
        if (PRIVATE_OR_TRADING_CHANNELS.contains(normalized)) {
            throw new BusinessRuleViolationException(
                "PRIVATE_WS_CHANNEL_FORBIDDEN",
                "Private or trading WebSocket channel '" + normalized + "' is forbidden in read-only engine."
            );
        }
        if (CHANNEL_TICKER.equals(normalized)
            || CHANNEL_SYSTEM_STATUS.equals(normalized)
            || CHANNEL_ALL_TRADES.equals(normalized)
            || CHANNEL_OB_L1.equals(normalized)
            || CHANNEL_OB_L2.equals(normalized)
            || CHANNEL_OB_UPDATES.equals(normalized)) {
            return;
        }
        if (normalized.startsWith("candlestick_")) {
            String code = normalized.substring("candlestick_".length());
            StrategyTimeframe.fromCode(code);
            return;
        }
        throw new BusinessRuleViolationException(
            "UNSUPPORTED_WS_CHANNEL",
            "Unsupported Delta public WebSocket channel: " + normalized
        );
    }

    public static List<Map<String, Object>> buildSubscriptionChannels(
        List<String> candleResolutions,
        boolean subscribeSystemStatus,
        boolean subscribeAllTrades
    ) {
        List<String> exchangeSymbols = MarketDataInstrumentCatalog.allApproved().stream()
            .map(MarketDataInstrumentCatalog.ApprovedInstrumentSpec::exchangeSymbol)
            .toList();

        List<Map<String, Object>> channels = new ArrayList<>();
        channels.add(channelEntry(CHANNEL_TICKER, exchangeSymbols));

        if (candleResolutions != null) {
            for (String resolution : candleResolutions) {
                StrategyTimeframe tf = StrategyTimeframe.fromCode(resolution.trim());
                String channelName = "candlestick_" + tf.getCode();
                validatePublicChannelName(channelName);
                channels.add(channelEntry(channelName, exchangeSymbols));
            }
        }
        if (subscribeAllTrades) {
            validatePublicChannelName(CHANNEL_ALL_TRADES);
            channels.add(channelEntry(CHANNEL_ALL_TRADES, exchangeSymbols));
        }
        if (subscribeSystemStatus) {
            validatePublicChannelName(CHANNEL_SYSTEM_STATUS);
            Map<String, Object> sys = new LinkedHashMap<>();
            sys.put("name", CHANNEL_SYSTEM_STATUS);
            channels.add(sys);
        }
        return List.copyOf(channels);
    }

    private static Map<String, Object> channelEntry(String name, List<String> symbols) {
        Map<String, Object> entry = new LinkedHashMap<>();
        entry.put("name", name);
        entry.put("symbols", symbols);
        return entry;
    }
}
