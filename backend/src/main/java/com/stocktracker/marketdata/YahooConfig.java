package com.stocktracker.marketdata;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.time.Duration;

/** Wires the free Yahoo Finance provider when {@code marketdata.provider=yahoo}. */
@Configuration
@ConditionalOnProperty(name = "marketdata.provider", havingValue = "yahoo")
public class YahooConfig {

    @Bean
    MarketDataProvider yahooMarketDataProvider(RestClient.Builder builder, MarketDataProperties props) {
        SimpleClientHttpRequestFactory timeouts = new SimpleClientHttpRequestFactory();
        timeouts.setConnectTimeout(Duration.ofSeconds(5));
        timeouts.setReadTimeout(Duration.ofSeconds(10));
        RestClient http = builder
                .baseUrl(props.yahoo().baseUrl())
                .requestFactory(timeouts)
                // Yahoo rejects requests without a browser-like User-Agent.
                .defaultHeader("User-Agent", "Mozilla/5.0 (compatible; stock-tracker)")
                .defaultHeader("Accept", "application/json")
                .build();
        return new YahooMarketDataProvider(http, props.yahoo().maxRequestsPerSecond());
    }
}
