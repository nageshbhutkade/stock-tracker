package com.stocktracker.marketdata;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;

import java.time.Clock;

/** Wires the Groww provider when {@code marketdata.provider=groww}. */
@Configuration
@ConditionalOnProperty(name = "marketdata.provider", havingValue = "groww")
public class GrowwConfig {

    @Bean
    RestClient growwRestClient(RestClient.Builder builder, MarketDataProperties props) {
        return builder.baseUrl(props.groww().baseUrl()).build();
    }

    @Bean
    GrowwTokenService growwTokenService(RestClient growwRestClient, MarketDataProperties props) {
        return new GrowwTokenService(props.groww(), growwRestClient, Clock.systemUTC());
    }

    @Bean
    MarketDataProvider growwMarketDataProvider(RestClient growwRestClient, GrowwTokenService tokens,
                                               MarketDataProperties props) {
        return new GrowwMarketDataProvider(growwRestClient, tokens, props.groww().maxRequestsPerSecond());
    }
}
