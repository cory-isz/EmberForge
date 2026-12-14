package emberforge.keyall;

import org.junit.jupiter.api.Test;

import java.time.ZoneId;
import java.time.ZonedDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ClockAlignTest {

    private static final ZoneId DETROIT = ZoneId.of("America/Detroit");

    private static ZonedDateTime at(int y, int mo, int d, int h, int mi, int s) {
        return ZonedDateTime.of(y, mo, d, h, mi, s, 0, DETROIT);
    }

    @Test
    void hourlyRunsOnTheHour() {
        assertEquals(at(2026, 12, 12, 16, 0, 0), ClockAlign.next(at(2026, 12, 12, 15, 58, 55), 60));
        assertEquals(at(2026, 12, 12, 16, 0, 0), ClockAlign.next(at(2026, 12, 12, 15, 0, 0).plusNanos(1), 60));
    }

    @Test
    void exactlyOnTheHourGoesToTheNextOne() {
        assertEquals(at(2026, 12, 12, 16, 0, 0), ClockAlign.next(at(2026, 12, 12, 15, 0, 0), 60));
    }

    @Test
    void wrapsPastMidnight() {
        assertEquals(at(2026, 12, 13, 0, 0, 0), ClockAlign.next(at(2026, 12, 12, 23, 30, 0), 60));
        assertEquals(at(2027, 1, 1, 0, 0, 0), ClockAlign.next(at(2026, 12, 31, 23, 59, 59), 60));
    }

    @Test
    void otherIntervals() {
        assertEquals(at(2026, 12, 12, 15, 30, 0), ClockAlign.next(at(2026, 12, 12, 15, 10, 0), 30));
        assertEquals(at(2026, 12, 12, 16, 0, 0), ClockAlign.next(at(2026, 12, 12, 15, 45, 0), 30));
        assertEquals(at(2026, 12, 12, 16, 0, 0), ClockAlign.next(at(2026, 12, 12, 14, 0, 0), 120));
        assertEquals(at(2026, 12, 13, 0, 0, 0), ClockAlign.next(at(2026, 12, 12, 22, 0, 0), 120));
    }

    @Test
    void springForwardGap() {
        // 2026-03-08 02:00 doesn't exist in Detroit; it becomes 03:00
        ZonedDateTime next = ClockAlign.next(at(2026, 3, 8, 1, 30, 0), 60);
        assertEquals(3, next.getHour());
        assertEquals(at(2026, 3, 8, 1, 30, 0).plusMinutes(30).toInstant(), next.toInstant());
    }

    @Test
    void fallBackOverlapStillMovesForward() {
        // 2026-11-01 01:00-02:00 happens twice in Detroit
        ZonedDateTime secondPass = at(2026, 11, 1, 1, 30, 0).withLaterOffsetAtOverlap();
        ZonedDateTime next = ClockAlign.next(secondPass, 60);
        assertEquals(2, next.getHour());
        assertEquals(30 * 60, next.toEpochSecond() - secondPass.toEpochSecond());

        ZonedDateTime firstPass = at(2026, 11, 1, 0, 30, 0);
        ZonedDateTime n1 = ClockAlign.next(firstPass, 60);
        assertEquals(30 * 60, n1.toEpochSecond() - firstPass.toEpochSecond());
    }
}
