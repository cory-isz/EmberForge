package admingui.panel.rewards;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.temporal.IsoFields;

/**
 * When "a new day" and "a new week" start for daily rewards and quests: at {@code reset-hour} in the configured
 * timezone. Tests swap in a fixed clock.
 */
public final class ResetClock {
   private static Clock clock = Clock.systemDefaultZone();
   private final ZoneId zone;
   private final int resetHour;

   public ResetClock(String timezone, int resetHour) {
      ZoneId parsed;
      try {
         parsed = timezone == null || timezone.isBlank() || timezone.equalsIgnoreCase("server") ? ZoneId.systemDefault() : ZoneId.of(timezone);
      } catch (RuntimeException e) {
         parsed = ZoneId.systemDefault();
      }
      this.zone = parsed;
      this.resetHour = Math.max(0, Math.min(23, resetHour));
   }

   /** For tests: make "now" whatever the given clock says. */
   public static void useClock(Clock testClock) {
      clock = testClock;
   }

   private ZonedDateTime now() {
      return ZonedDateTime.now(clock).withZoneSameInstant(this.zone);
   }

   /** The current reward day (days before the reset hour still count as yesterday). */
   public LocalDate today() {
      return this.now().minusHours(this.resetHour).toLocalDate();
   }

   public long dayNumber() {
      return this.today().toEpochDay();
   }

   /** e.g. "2026-W44" */
   public String weekKey() {
      LocalDate today = this.today();
      return today.get(IsoFields.WEEK_BASED_YEAR) + "-W" + today.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR);
   }

   public String dayKey() {
      return this.today().toString();
   }

   public Duration untilNextDay() {
      ZonedDateTime next = this.today().plusDays(1).atStartOfDay(this.zone).plusHours(this.resetHour);
      return Duration.between(this.now(), next);
   }

   public Duration untilNextWeek() {
      LocalDate today = this.today();
      LocalDate nextMonday = today.plusDays(8 - today.getDayOfWeek().getValue());
      return Duration.between(this.now(), nextMonday.atStartOfDay(this.zone).plusHours(this.resetHour));
   }

   public static String format(Duration duration) {
      long minutes = Math.max(0L, duration.toMinutes());
      long days = minutes / 1440L;
      long hours = minutes % 1440L / 60L;
      long mins = minutes % 60L;
      return days > 0L ? days + "d " + hours + "h" : hours > 0L ? hours + "h " + mins + "m" : mins + "m";
   }
}
