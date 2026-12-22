package com.stocktracker.config;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:pwtest;DB_CLOSE_DELAY=-1",
        "marketdata.provider=mock",
        "news.initial-delay=3600000",
        "screener.download-constituents=false",
        "app.password=s3cret-pass",
        "app.allowed-origins=https://tracker.pages.dev"})
class PasswordFilterTest {

    private static final String ORIGIN = "https://tracker.pages.dev";

    @Autowired
    MockMvc mvc;

    @Test
    void rejectsMissingOrWrongPassword() throws Exception {
        mvc.perform(get("/api/status")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/status").header(PasswordFilter.HEADER, "wrong")).andExpect(status().isUnauthorized());
    }

    @Test
    void acceptsPasswordInHeaderOrWebSocketQuery() throws Exception {
        mvc.perform(get("/api/status").header(PasswordFilter.HEADER, "s3cret-pass")).andExpect(status().isOk());
        mvc.perform(get("/api/status").param("key", "s3cret-pass")).andExpect(status().isOk());
    }

    @Test
    void unauthorisedAnswerStillCarriesCorsHeaders() throws Exception {
        // Otherwise the browser reports a CORS error and the app can't tell it needs a password.
        mvc.perform(get("/api/status").header("Origin", ORIGIN))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string("Access-Control-Allow-Origin", ORIGIN));
    }

    @Test
    void corsPreflightNeedsNoPassword() throws Exception {
        mvc.perform(options("/api/watchlist").header("Origin", ORIGIN)
                        .header("Access-Control-Request-Method", "POST")
                        .header("Access-Control-Request-Headers", "content-type,x-app-key"))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", ORIGIN));
    }

    @Test
    void healthCheckStaysOpen() throws Exception {
        mvc.perform(get("/actuator/health")).andExpect(status().isOk());
    }
}
