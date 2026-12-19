package com.algoforge.service.strategy;

import com.algoforge.enums.StrategyCategory;
import java.util.List;

/**
 * Compile-time catalog of AlgoForge's five initial native strategy logical identities.
 * Phase 17.2 defines registry identities only (zero entry/exit rules, indicators, or executable specs).
 */
public final class NativeStrategyIdentityCatalog {

    public record NativeStrategyIdentity(
        StrategyCategory category,
        String defaultSlug,
        String displayName,
        String description
    ) {
    }

    private static final List<NativeStrategyIdentity> IDENTITIES = List.of(
        new NativeStrategyIdentity(
            StrategyCategory.TREND_FOLLOWING,
            "native-trend-following",
            "Trend Following",
            "Logical registry identity for sustained directional trend-following strategies. Executable rules deferred to Phase 17.3/17.4."
        ),
        new NativeStrategyIdentity(
            StrategyCategory.TREND_PULLBACK,
            "native-trend-pullback",
            "Trend Pullback",
            "Logical registry identity for pullback continuation within established trends. Executable rules deferred to Phase 17.3/17.4."
        ),
        new NativeStrategyIdentity(
            StrategyCategory.BREAKOUT,
            "native-breakout",
            "Breakout",
            "Logical registry identity for consolidation and volatility range breakout strategies. Executable rules deferred to Phase 17.3/17.4."
        ),
        new NativeStrategyIdentity(
            StrategyCategory.MEAN_REVERSION,
            "native-mean-reversion",
            "Mean Reversion",
            "Logical registry identity for statistical deviation and range mean-reversion strategies. Executable rules deferred to Phase 17.3/17.4."
        ),
        new NativeStrategyIdentity(
            StrategyCategory.MOMENTUM,
            "native-momentum",
            "Momentum",
            "Logical registry identity for directional momentum continuation strategies. Executable rules deferred to Phase 17.3/17.4."
        )
    );

    private NativeStrategyIdentityCatalog() {
    }

    public static List<NativeStrategyIdentity> all() {
        return IDENTITIES;
    }
}
