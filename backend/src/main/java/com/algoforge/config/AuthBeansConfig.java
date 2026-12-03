package com.algoforge.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

/** Provides authentication cryptographic beans configured from {@link AuthSecurityProperties}. */
@Configuration
@EnableConfigurationProperties(AuthSecurityProperties.class)
public class AuthBeansConfig {

    @Bean
    public PasswordEncoder passwordEncoder(AuthSecurityProperties properties) {
        return new BCryptPasswordEncoder(properties.getBcryptStrength());
    }
}
