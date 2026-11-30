package com.algoforge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.algoforge.common.persistence.StrategyTimeframeConverter;
import com.algoforge.entity.StrategyEntity;
import com.algoforge.entity.StrategyVersionEntity;
import com.algoforge.enums.AllowedDirection;
import com.algoforge.enums.DeploymentStatus;
import com.algoforge.enums.DeploymentTargetMode;
import com.algoforge.enums.StrategyLifecycleState;
import com.algoforge.enums.StrategyParamType;
import com.algoforge.enums.StrategyTimeframe;
import com.algoforge.enums.TimeframeRole;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class StrategyManagementUnitTest {

    @Test
    void v3EnumsAndTimeframeConverterMatchDatabaseValuesExactly() {
        assertEquals(9, StrategyLifecycleState.values().length);
        assertEquals(5, StrategyParamType.values().length);
        assertEquals(3, AllowedDirection.values().length);
        assertEquals(7, StrategyTimeframe.values().length);
        assertEquals(3, TimeframeRole.values().length);
        assertEquals(2, DeploymentTargetMode.values().length);
        assertEquals(6, DeploymentStatus.values().length);

        StrategyTimeframeConverter converter = new StrategyTimeframeConverter();
        assertEquals("1m", converter.convertToDatabaseColumn(StrategyTimeframe.M1));
        assertEquals("5m", converter.convertToDatabaseColumn(StrategyTimeframe.M5));
        assertEquals("15m", converter.convertToDatabaseColumn(StrategyTimeframe.M15));
        assertEquals("30m", converter.convertToDatabaseColumn(StrategyTimeframe.M30));
        assertEquals("1h", converter.convertToDatabaseColumn(StrategyTimeframe.H1));
        assertEquals("4h", converter.convertToDatabaseColumn(StrategyTimeframe.H4));
        assertEquals("1d", converter.convertToDatabaseColumn(StrategyTimeframe.D1));

        for (StrategyTimeframe tf : StrategyTimeframe.values()) {
            assertEquals(tf, converter.convertToEntityAttribute(tf.getCode()));
        }
        assertThrows(IllegalArgumentException.class, () -> StrategyTimeframe.fromCode("2h"));
    }

    @Test
    void strategyVersionLifecycleAndImmutabilityGuardRulesWork() {
        StrategyEntity s1 = new StrategyEntity();
        s1.setSlug("ema-trend");
        s1.setName("EMA Trend");
        StrategyEntity s2 = new StrategyEntity();
        assertEquals(s1, s1);
        assertNotEquals(s1, s2);
        assertTrue(s1.toString().contains("ema-trend"));

        class TestableVersion extends StrategyVersionEntity {
            void triggerPrePersist() { onCreate(); }
            void triggerPostLoad() { onLoad(); }
            void triggerPreUpdate() { onUpdate(); }
        }

        TestableVersion invalidNonDev = new TestableVersion();
        invalidNonDev.setVersionSemver("1.0.0");
        invalidNonDev.setLifecycleState(StrategyLifecycleState.BACKTESTING);
        invalidNonDev.setIsImmutable(false);
        assertThrows(IllegalStateException.class, invalidNonDev::triggerPrePersist);

        TestableVersion locked = new TestableVersion();
        locked.setVersionSemver("1.0.0");
        locked.setLifecycleState(StrategyLifecycleState.DEVELOPMENT);
        locked.setIsImmutable(false);
        locked.triggerPrePersist();
        assertFalse(locked.getIsImmutable());

        locked.setLifecycleState(StrategyLifecycleState.BACKTESTING);
        locked.setIsImmutable(true);
        locked.setLockedAtUtc(Instant.now());
        locked.triggerPreUpdate();
        locked.triggerPostLoad();

        locked.setIsImmutable(false);
        assertThrows(IllegalStateException.class, locked::triggerPreUpdate);
    }
}
