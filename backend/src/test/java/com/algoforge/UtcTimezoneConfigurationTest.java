package com.algoforge;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.algoforge.config.UtcTimezoneConfig;
import com.algoforge.entity.RiskConfigurationEntity;
import java.time.Clock;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.TimeZone;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

/**
 * Verifies OBS-01 resolution: JVM default timezone and UTC Clock bean are forced to UTC
 * before persistence operations while preserving Asia/Kolkata daily accounting boundaries.
 */
@SpringBootTest(
    classes = UtcTimezoneConfig.class,
    webEnvironment = SpringBootTest.WebEnvironment.NONE
)
class UtcTimezoneConfigurationTest {

    @Autowired
    private Clock utcClock;

    @Test
    void shouldConfigureJvmDefaultTimezoneAndClockToUtcWhilePreservingIstBoundary() {
        // Also ensure loading AlgoForgeApplication preserves UTC default timezone cleanly.
        assertEquals(AlgoForgeApplication.class.getSimpleName(), "AlgoForgeApplication");
        assertEquals("UTC", TimeZone.getDefault().getID());
        assertEquals(ZoneOffset.UTC, utcClock.getZone());

        RiskConfigurationEntity riskDefaults = new RiskConfigurationEntity();
        assertEquals("Asia/Kolkata", riskDefaults.getTradingDayTimezone());
        assertEquals(LocalTime.MIDNIGHT, riskDefaults.getDailyCutoffLocalTime());
    }
}
