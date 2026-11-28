package admingui.panel.teams;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import admingui.panel.TestServer;
import org.bukkit.event.inventory.ClickType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

class TeamChatTest extends TestServer {
   private TeamManager teams;
   private PlayerMock alice;
   private PlayerMock bob;
   private PlayerMock outsider;

   @BeforeEach
   void setUp() {
      this.teams = new TeamManager(this.plugin);
      this.teams.load();
      this.server.getPluginManager().registerEvents(new TeamListener(this.teams), this.plugin);
      this.alice = this.server.addPlayer("Alice");
      this.bob = this.server.addPlayer("Bob");
      this.outsider = this.server.addPlayer("Outsider");
   }

   private void sameTeam() {
      this.teams.create(this.alice, "Wolves", "WLF");
      this.teams.invite(this.alice, this.bob);
      this.teams.accept(this.bob, null);
      messages(this.alice);
      messages(this.bob);
      messages(this.outsider);
   }

   private void chat(PlayerMock player, String message) {
      player.chat(message);
      this.server.getScheduler().waitAsyncEventsFinished();
      this.tick(2);
   }

   @Test
   void teamChatOnlyReachesTeam() {
      this.sameTeam();
      this.teams.setChatMode(this.alice, TeamManager.ChatMode.TEAM);
      messages(this.alice);
      this.chat(this.alice, "secret plan");
      assertTrue(received(this.bob, "secret plan"));
      assertFalse(received(this.outsider, "secret plan"));
   }

   @Test
   void quickPrefixSendsToTeam() {
      this.sameTeam();
      this.chat(this.alice, "!meet at base");
      assertTrue(messages(this.bob).stream().anyMatch(line -> line.contains("[Team]") && line.contains("meet at base")));
      assertFalse(received(this.outsider, "meet at base"));
   }

   @Test
   void createTeamThroughMenuPrompts() {
      TeamMenus.open(this.outsider);
      this.outsider.simulateInventoryClick(this.outsider.getOpenInventory(), ClickType.LEFT, 11);
      this.tick(1);
      this.chat(this.outsider, "Ravens");
      this.chat(this.outsider, "RVN");
      Team team = this.teams.teamOf(this.outsider.getUniqueId());
      assertNotNull(team, () -> String.valueOf(messages(this.outsider)));
      assertEquals("Ravens", team.name());
      assertEquals("RVN", team.tag());
   }
}
