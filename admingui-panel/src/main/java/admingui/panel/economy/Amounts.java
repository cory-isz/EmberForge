package admingui.panel.economy;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Money amounts players type: {@code 500}, {@code 1,250}, {@code 2.5k}, {@code 100m}, {@code 1.5b}, {@code 1t}.
 * Used by /pay, /eco, the team bank and /ah sell, so they all understand the same shorthand.
 */
public final class Amounts {
   /** A plain number (commas allowed between digits), then an optional k / m / b / t. Nothing else. */
   private static final Pattern AMOUNT = Pattern.compile("(\\d[\\d,]*(?:\\.\\d+)?|\\.\\d+)\\s*([kmbt]?)");

   private Amounts() {
   }

   /** The amount, rounded to cents, or -1 if the text isn't an amount (letters, negatives, "1e9", too big...). */
   public static double parse(String text) {
      if (text == null) {
         return -1.0;
      }
      Matcher matcher = AMOUNT.matcher(text.trim().toLowerCase(Locale.ROOT));
      if (!matcher.matches()) {
         return -1.0;
      }
      double number;
      try {
         number = Double.parseDouble(matcher.group(1).replace(",", ""));
      } catch (NumberFormatException e) {
         return -1.0;
      }
      double multiplier = switch (matcher.group(2)) {
         case "k" -> 1e3;
         case "m" -> 1e6;
         case "b" -> 1e9;
         case "t" -> 1e12;
         default -> 1.0;
      };
      double value = number * multiplier;
      // past 1e15, doubles can't hold cents exactly any more
      return Double.isFinite(value) && value <= 1e15 ? Math.round(value * 100.0) / 100.0 : -1.0;
   }
}
