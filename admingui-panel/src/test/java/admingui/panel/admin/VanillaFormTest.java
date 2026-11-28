package admingui.panel.admin;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** Commands that share a vanilla name hand vanilla-style use back to vanilla, so /ban @p still works. */
class VanillaFormTest {
   private static String[] a(String s) {
      return s.isEmpty() ? new String[0] : s.split(" ");
   }

   @Test
   void vanillaUsesGoToVanilla() {
      assertTrue(AdminCommands.vanillaForm("ban", a("@p")));
   }

   @Test
   void panelUsesStayInThePanel() {
      assertFalse(AdminCommands.vanillaForm("ban", a("Griefer 7d griefing")));
      assertFalse(AdminCommands.vanillaForm("fly", a("@a")));
   }
}
