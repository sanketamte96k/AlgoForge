package com.algoforge.config;

import java.util.Locale;
import java.util.Set;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.flyway.autoconfigure.FlywayConfigurationCustomizer;
import org.springframework.boot.flyway.autoconfigure.FlywayMigrationStrategy;
import org.springframework.boot.flyway.autoconfigure.FlywayProperties;
import org.springframework.boot.jdbc.autoconfigure.DataSourceProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.util.StringUtils;

/**
 * Enforces strict separation between the least-privilege runtime DataSource (algoforge_app)
 * and the dedicated Flyway migration DataSource (algoforge_migrator).
 * When Flyway is enabled, startup fails fast if dedicated migration credentials are missing,
 * empty, or point to a runtime-only database user instead of falling back silently.
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnClass(Flyway.class)
@ConditionalOnBean({ FlywayProperties.class, DataSourceProperties.class })
@ConditionalOnProperty(prefix = "spring.flyway", name = "enabled", havingValue = "true")
public class FlywayDatasourceSeparationConfig {

    private static final Set<String> RESERVED_RUNTIME_USERS = Set.of(
        "algoforge_app",
        "algoforge_runtime",
        "algoforge_dev_user"
    );

    @Bean
    FlywayConfigurationCustomizer flywayDatasourceSeparationCustomizer(
        FlywayProperties flywayProperties,
        DataSourceProperties dataSourceProperties
    ) {
        validateSeparation(flywayProperties, dataSourceProperties);
        return configuration -> validateSeparation(flywayProperties, dataSourceProperties);
    }

    @Bean
    FlywayMigrationStrategy flywayDatasourceSeparationStrategy(
        FlywayProperties flywayProperties,
        DataSourceProperties dataSourceProperties,
        ObjectProvider<DataSource> runtimeDataSourceProvider
    ) {
        return flyway -> {
            validateSeparation(flywayProperties, dataSourceProperties);
            DataSource migrationDataSource = flyway.getConfiguration().getDataSource();
            if (migrationDataSource == null) {
                throw new IllegalStateException(
                    "Flyway migration DataSource is null; refusing to execute migrations."
                );
            }
            DataSource runtimeDataSource = runtimeDataSourceProvider.getIfUnique();
            if (runtimeDataSource != null && migrationDataSource == runtimeDataSource) {
                throw new IllegalStateException(
                    "Flyway migration DataSource cannot reuse the runtime application DataSource."
                );
            }
            flyway.migrate();
        };
    }

    static void validateSeparation(
        FlywayProperties flywayProperties,
        DataSourceProperties dataSourceProperties
    ) {
        String flywayUrl = flywayProperties.getUrl();
        String flywayUser = flywayProperties.getUser();
        String flywayPassword = flywayProperties.getPassword();
        String runtimeUser = dataSourceProperties.getUsername();

        if (!StringUtils.hasText(flywayUrl)) {
            throw new IllegalStateException(
                "Flyway requires an explicit migration JDBC URL (spring.flyway.url / FLYWAY_URL); "
                    + "falling back to the runtime application DataSource is prohibited."
            );
        }
        if (!StringUtils.hasText(flywayUser) || !StringUtils.hasText(flywayPassword)) {
            throw new IllegalStateException(
                "Flyway is enabled without dedicated migration credentials "
                    + "(spring.flyway.user / FLYWAY_USER and spring.flyway.password / FLYWAY_PASSWORD). "
                    + "Runtime datasource fallback is prohibited."
            );
        }
        String normalizedFlywayUser = flywayUser.trim().toLowerCase(Locale.ROOT);
        if (RESERVED_RUNTIME_USERS.contains(normalizedFlywayUser)) {
            throw new IllegalStateException(
                "Flyway cannot use least-privilege runtime database user '" + flywayUser
                    + "'. Configure the dedicated migration account via FLYWAY_USER and FLYWAY_PASSWORD."
            );
        }
        if (StringUtils.hasText(runtimeUser) && runtimeUser.trim().equalsIgnoreCase(flywayUser.trim())) {
            throw new IllegalStateException(
                "Flyway migration user ('" + flywayUser
                    + "') must be distinct from the runtime datasource user ('" + runtimeUser + "')."
            );
        }
    }
}
