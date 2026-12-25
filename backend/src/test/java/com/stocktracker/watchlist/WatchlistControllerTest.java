package com.stocktracker.watchlist;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:test;DB_CLOSE_DELAY=-1",
        "marketdata.provider=mock",
        "news.initial-delay=3600000", "backtest.initial-delay=3600000", "papertrade.initial-delay=3600000",
        "screener.download-constituents=false"})
class WatchlistControllerTest {

    @Autowired
    MockMvc mvc;

    @Test
    void seedsAddsAndRejectsDuplicates() throws Exception {
        mvc.perform(get("/api/watchlist"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].key").value("NSE:RELIANCE"));

        String body = "{\"exchange\":\"BSE\",\"symbol\":\"sbin\"}";
        mvc.perform(post("/api/watchlist").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.key").value("BSE:SBIN"));
        mvc.perform(post("/api/watchlist").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isConflict());
    }

    @Test
    void rejectsBadSymbol() throws Exception {
        mvc.perform(post("/api/watchlist").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"exchange\":\"NSE\",\"symbol\":\"bad symbol!\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void statusShowsMockProvider() throws Exception {
        mvc.perform(get("/api/status"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.provider").value("mock"));
    }
}
