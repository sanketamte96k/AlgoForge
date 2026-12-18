package com.algoforge.config;

import java.net.http.HttpClient;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/**
 * HTTP client configuration for read-only Delta Exchange India public REST market-data calls.
 * Configures explicit connect and read timeouts without any authentication interceptors or keys.
 */
@Configuration
public class MarketDataHttpClientConfig {

    @Bean
    @Qualifier("deltaIndiaPublicRestClient")
    public RestClient deltaIndiaRestClient(MarketDataProperties properties) {
        MarketDataProperties.DeltaIndiaProperties deltaProps = properties.getDeltaIndia();
        HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(deltaProps.getConnectTimeout())
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(deltaProps.getReadTimeout());
        return RestClient.builder()
            .requestFactory(requestFactory)
            .build();
    }
}
