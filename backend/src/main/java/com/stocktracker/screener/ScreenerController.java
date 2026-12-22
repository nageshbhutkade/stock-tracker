package com.stocktracker.screener;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.Locale;
import java.util.concurrent.CompletableFuture;

@RestController
@RequestMapping("/api/screener")
public class ScreenerController {

    private final ScreenerService screener;

    public ScreenerController(ScreenerService screener) {
        this.screener = screener;
    }

    /** Every index and horizon in one response; the page uses this. */
    @GetMapping("/all")
    public ScreenerService.Overview all() {
        return screener.overview();
    }

    /** One tab: {@code universe=nifty50|midcap_select}, {@code horizon=weekly|monthly}. */
    @GetMapping
    public ScreenerService.Result latest(@RequestParam(defaultValue = "nifty50") String universe,
                                         @RequestParam(defaultValue = "monthly") String horizon) {
        try {
            return screener.latest(IndexUniverse.valueOf(universe.toUpperCase(Locale.ROOT)),
                    Horizon.valueOf(horizon.toUpperCase(Locale.ROOT)));
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "universe must be nifty50 or midcap_select; horizon must be weekly or monthly");
        }
    }

    /** Start a fresh scan in the background; poll /all until "scanning" is false. */
    @PostMapping("/refresh")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public void refresh() {
        CompletableFuture.runAsync(screener::refresh);
    }
}
