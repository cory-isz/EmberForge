package admingui.panel.suite;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import admingui.panel.TestServer;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

class SuiteCommandsTest extends TestServer {
   private static final List<String> STAFF_ONLY = List.of(
      "gm", "heal", "stafftp", "history", "case", "timeline", "trust", "repairitems", "flyspeed", "echest", "craft", "hat", "anvil", "unjail");

   @Test
   void regularPlayersCantUseStaffCommands() {
      PlayerMock player = this.server.addPlayer("Player");
      for (String command : STAFF_ONLY) {
         assertFalse(SuiteCommands.allowed(player, command, new String[]{"creative"}), command);
      }
      assertFalse(SuiteCommands.allowed(player, "clear", new String[]{"Someone"}), "clear someone else");
      assertTrue(SuiteCommands.allowed(player, "clear", new String[0]), "clear yourself");
      assertTrue(SuiteCommands.allowed(player, "rules", new String[0]), "rules stay open");
      assertTrue(SuiteCommands.allowed(player, "discord", new String[0]), "discord stays open");

      PlayerMock op = this.server.addPlayer("Owner");
      op.setOp(true);
      for (String command : STAFF_ONLY) {
         assertTrue(SuiteCommands.allowed(op, command, new String[]{"creative", "Player"}), command);
      }
   }

   @Test
   void gamemodeOnOthersNeedsTheOthersPermission() {
      PlayerMock player = this.server.addPlayer("Builder");
      player.addAttachment(this.plugin, "adminpanel.tools.gamemode", true);
      assertTrue(SuiteCommands.allowed(player, "gm", new String[]{"creative"}), "self");
      assertTrue(SuiteCommands.allowed(player, "gm", new String[]{"creative", "builder"}), "self by name");
      assertFalse(SuiteCommands.allowed(player, "gm", new String[]{"creative", "Someone"}), "someone else");
      player.addAttachment(this.plugin, "adminpanel.tools.gamemode.others", true);
      assertTrue(SuiteCommands.allowed(player, "gm", new String[]{"creative", "Someone"}), "with .others");
   }
}
