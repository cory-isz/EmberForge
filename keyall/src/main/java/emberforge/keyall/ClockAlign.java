package emberforge.keyall;

import java.time.LocalDate;
import java.time.ZonedDateTime;

/** Finds the next run time lined up with the clock, counted from midnight (60 minutes = every :00). */
public final class ClockAlign {

    private static final int MINUTES_PER_DAY = 24 * 60;

    private ClockAlign() {
    }

    /** The next run strictly after {@code now}. Intervals are counted from midnight each day. */
    public static ZonedDateTime next(ZonedDateTime now, long intervalMinutes) {
        long interval = Math.max(1, Math.min(intervalMinutes, MINUTES_PER_DAY));
        int minuteOfDay = now.getHour() * 60 + now.getMinute();
        long nextMinute = (minuteOfDay / interval + 1) * interval;
        LocalDate day = now.toLocalDate();
        if (nextMinute >= MINUTES_PER_DAY) {
            day = day.plusDays(1);
            nextMinute = 0;
        }
        ZonedDateTime candidate = day.atTime((int) (nextMinute / 60), (int) (nextMinute % 60)).atZone(now.getZone());
        if (!candidate.isAfter(now)) {
            // clocks went back an hour and this local time happens twice: take the second one
            candidate = candidate.withLaterOffsetAtOverlap();
        }
        if (!candidate.isAfter(now)) {
            candidate = next(now.plusMinutes(interval), intervalMinutes);
        }
        return candidate;
    }
}
