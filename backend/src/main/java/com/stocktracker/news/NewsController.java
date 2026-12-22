package com.stocktracker.news;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/flags")
public class NewsController {

    private final NewsService news;

    public NewsController(NewsService news) {
        this.news = news;
    }

    /** Green/red/mixed flags by stock key, e.g. {"NSE:LT": {...}}. Stocks with nothing notable are absent. */
    @GetMapping
    public Map<String, NewsService.Flag> flags() {
        return news.flags();
    }
}
