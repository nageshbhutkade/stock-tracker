package com.stocktracker.marketdata;

import com.fasterxml.jackson.databind.JsonNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Map;

/**
 * Supplies a Groww access token. Uses the configured token as-is, or exchanges
 * API key + secret for one ("approval" flow) and caches it until it expires.
 */
public class GrowwTokenService {

    private static final Logger log = LoggerFactory.getLogger(GrowwTokenService.class);

    private final MarketDataProperties.Groww config;
    private final RestClient http;
    private final Clock clock;

    private String cachedToken;
    private Instant cachedUntil = Instant.EPOCH;

    public GrowwTokenService(MarketDataProperties.Groww config, RestClient http, Clock clock) {
        this.config = config;
        this.http = http;
        this.clock = clock;
    }

    public synchronized String token() {
        if (hasText(config.accessToken())) {
            return config.accessToken();
        }
        if (!hasText(config.apiKey()) || !hasText(config.apiSecret())) {
            throw new IllegalStateException(
                    "Groww needs GROWW_ACCESS_TOKEN, or GROWW_API_KEY and GROWW_API_SECRET");
        }
        if (cachedToken != null && clock.instant().isBefore(cachedUntil)) {
            return cachedToken;
        }
        String timestamp = String.valueOf(clock.instant().getEpochSecond());
        JsonNode body = http.post()
                .uri("/v1/token/api/access")
                .header("Authorization", "Bearer " + config.apiKey())
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("key_type", "approval",
                        "checksum", checksum(config.apiSecret(), timestamp),
                        "timestamp", timestamp))
                .retrieve()
                .body(JsonNode.class);
        if (body == null || !body.hasNonNull("token")) {
            throw new IllegalStateException("Groww token response had no token");
        }
        cachedToken = body.get("token").asText();
        // Tokens expire daily; refresh well before, every 6 hours.
        cachedUntil = clock.instant().plus(Duration.ofHours(6));
        log.info("Obtained a new Groww access token");
        return cachedToken;
    }

    /** Forget the cached token, e.g. after a 401. */
    public synchronized void invalidate() {
        cachedToken = null;
        cachedUntil = Instant.EPOCH;
    }

    /** SHA-256 hex of secret + timestamp, as Groww's approval flow requires. */
    static String checksum(String secret, String timestamp) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest((secret + timestamp).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static boolean hasText(String s) {
        return s != null && !s.isBlank();
    }
}
