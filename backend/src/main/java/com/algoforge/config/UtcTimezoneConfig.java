package com.algoforge.config;

import jakarta.annotation.PostConstruct;
import java.time.Clock;
import java.time.ZoneOffset;
import java.util.TimeZone;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Ensures JVM default timezone is normalized to UTC across both standalone runs and Spring test
 * contexts before persistence operations bind temporal types (OBS-01), while leaving the
 * Asia/Kolkata daily accounting boundary intact.
 */
@Configuration
public class UtcTimezoneConfig {

    public static final TimeZone UTC_TIMEZONE = TimeZone.getTimeZone(ZoneOffset.UTC);

    @PostConstruct
    public void enforceUtcDefaultTimezone() {
        if (!"UTC".equals(TimeZone.getDefault().getID())) {
            TimeZone.setDefault(UTC_TIMEZONE);
        }
    }

    @Bean
    public Clock utcClock() {
        return Clock.systemUTC();
    }
}
