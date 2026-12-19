package com.algoforge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.context.annotation.Configuration;
import org.springframework.boot.flyway.autoconfigure.FlywayAutoConfiguration;
import org.springframework.boot.hibernate.autoconfigure.HibernateJpaAutoConfiguration;
import org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration;
import org.springframework.boot.jdbc.autoconfigure.DataSourceTransactionManagerAutoConfiguration;
import org.springframework.boot.jdbc.autoconfigure.JdbcTemplateAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.env.Environment;

/**
 * Verifies that application.yml resolves .env settings without connecting to MySQL
 * or executing Flyway migrations. Never logs or prints secret values.
 */
@SpringBootTest(
    classes = ConfigBindingTest.TestConfig.class,
    webEnvironment = SpringBootTest.WebEnvironment.NONE
)
class ConfigBindingTest {

    @Configuration
    @EnableAutoConfiguration(exclude = {
        DataSourceAutoConfiguration.class,
        DataSourceTransactionManagerAutoConfiguration.class,
        JdbcTemplateAutoConfiguration.class,
        HibernateJpaAutoConfiguration.class,
        FlywayAutoConfiguration.class
    })
    static class TestConfig {
    }

    @Autowired
    private Environment env;

    @Test
    void shouldBindEnvironmentAndApplicationPropertiesSafely() {
        assertEquals("8080", env.getProperty("server.port"));
        assertTrue(java.util.Arrays.asList(env.getActiveProfiles()).contains("dev"));

        assertEquals(
            "jdbc:mysql://127.0.0.1:3306/algoforge_dev?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC&connectionTimeZone=UTC&characterEncoding=UTF-8",
            env.getProperty("spring.datasource.url")
        );
        assertEquals("algoforge_app", env.getProperty("spring.datasource.username"));

        String resolvedPassword = env.getProperty("spring.datasource.password");
        assertNotNull(resolvedPassword);
        assertFalse(resolvedPassword.isBlank());

        assertEquals("none", env.getProperty("spring.jpa.hibernate.ddl-auto"));

        assertEquals("classpath:db/migration", env.getProperty("spring.flyway.locations"));
        assertEquals(
            "jdbc:mysql://127.0.0.1:3306/algoforge_dev?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC&connectionTimeZone=UTC&characterEncoding=UTF-8",
            env.getProperty("spring.flyway.url")
        );
        // Flyway credentials must never silently fall back to runtime DB_USER (algoforge_app) / DB_PASSWORD.
        String flywayUser = env.getProperty("spring.flyway.user");
        assertTrue(flywayUser == null || flywayUser.isBlank() || !"algoforge_app".equalsIgnoreCase(flywayUser.trim()));
        assertFalse("algoforge_app".equalsIgnoreCase(flywayUser));
        assertEquals("false", env.getProperty("spring.flyway.baseline-on-migrate"));
        assertEquals("true", env.getProperty("spring.flyway.validate-on-migrate"));
        assertEquals("false", env.getProperty("spring.flyway.out-of-order"));
        assertEquals("true", env.getProperty("spring.flyway.clean-disabled"));
        assertEquals("algoforge_dev", env.getProperty("spring.flyway.schemas"));

        assertEquals("false", env.getProperty("algoforge.exchange.delta-india.enabled"));
    }
}
