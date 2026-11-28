package admingui.panel.economy;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class AmountsTest {
   @Test
   void shortNumbers() {
      assertEquals(500.0, Amounts.parse("500"));
      assertEquals(1250.0, Amounts.parse("1,250"));
      assertEquals(2500.0, Amounts.parse("2.5k"));
      assertEquals(100_000_000.0, Amounts.parse("100m"));
      assertEquals(100_000_000.0, Amounts.parse("100M"));
      assertEquals(1_500_000_000.0, Amounts.parse("1.5b"));
      assertEquals(1_000_000_000_000.0, Amounts.parse("1t"));
      assertEquals(500.0, Amounts.parse(".5k"));
      assertEquals(12.35, Amounts.parse("12.345"), "rounded to cents");
      assertEquals(2_000_000.0, Amounts.parse(" 2 m "), "spaces around are fine");
   }

   @Test
   void notAmounts() {
      for (String bad : new String[]{"", "abc", "-5", "-5k", "NaN", "Infinity", "1e9", "0x10", "5kk", "k", "1.2.3", "5q", "9999999t"}) {
         assertEquals(-1.0, Amounts.parse(bad), bad);
      }
      assertEquals(-1.0, Amounts.parse(null));
   }
}
