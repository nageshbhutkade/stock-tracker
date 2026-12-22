package com.stocktracker.live;

import java.time.DayOfWeek;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;

/** NSE/BSE cash-market window with a little margin. Exchange holidays are not handled yet. */
public final class MarketHours {

    public static final ZoneId IST = ZoneId.of("Asia/Kolkata");
    private static final LocalTime OPEN = LocalTime.of(9, 0);
    private static final LocalTime CLOSE = LocalTime.of(15, 45);

    private MarketHours() {
    }

    public static boolean isOpen(ZonedDateTime time) {
        ZonedDateTime ist = time.withZoneSameInstant(IST);
        DayOfWeek day = ist.getDayOfWeek();
        if (day == DayOfWeek.SATURDAY || day == DayOfWeek.SUNDAY) return false;
        LocalTime t = ist.toLocalTime();
        return !t.isBefore(OPEN) && t.isBefore(CLOSE);
    }
}
