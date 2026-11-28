package admingui.panel.teams;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

import admingui.panel.TestServer;
import java.util.ArrayList;
import java.util.List;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

/** /team must reach AdminGUIPanel even when something else (like vanilla's /team) already has the label. */
class TeamLabelTest extends TestServer {
   private static Command recording(String name, List<String> log) {
      return new Command(name) {
         @Override
         public boolean execute(CommandSender sender, String label, String[] args) {
            log.add(name);
            return true;
         }
      };
   }

   @Test
   void claimsTeamFromAnotherCommand() {
      List<String> ran = new ArrayList<>();
      Command vanilla = recording("team", ran);
      this.server.getCommandMap().getKnownCommands().put("team", vanilla);
      Command ours = recording("ours", ran);

      TeamCommand.claimLabels(this.plugin, ours);

      PlayerMock player = this.server.addPlayer();
      player.performCommand("team");
      player.performCommand("clan");
      assertEquals(List.of("ours", "ours"), ran);
      assertSame(ours, this.server.getCommandMap().getKnownCommands().get("teams"));
   }
}
