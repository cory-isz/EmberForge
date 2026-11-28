package admingui.panel.teams;

import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import admingui.panel.TestServer;
import admingui.panel.gui.Menu;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

/** Opens every team menu and clicks every button, failing on any error the menu system logs. */
class TeamMenusTest extends TestServer {
   private final List<String> errors = new ArrayList<>();
   private final Handler errorCatcher = new Handler() {
      @Override
      public void publish(LogRecord record) {
         if (record.getLevel().intValue() >= Level.WARNING.intValue()) {
            TeamMenusTest.this.errors.add(record.getMessage() + (record.getThrown() == null ? "" : ": " + record.getThrown()));
         }
      }

      @Override
      public void flush() {
      }

      @Override
      public void close() {
      }
   };
   private TeamManager teams;
   private PlayerMock owner;
   private PlayerMock member;

   @BeforeEach
   void setUp() {
      this.plugin.getLogger().addHandler(this.errorCatcher);
      this.teams = new TeamManager(this.plugin);
      this.teams.load();
      this.owner = this.server.addPlayer("Owner");
      this.member = this.server.addPlayer("Member");
   }

   @AfterEach
   void detach() {
      this.plugin.getLogger().removeHandler(this.errorCatcher);
   }

   private Inventory top(PlayerMock player) {
      return player.getOpenInventory().getTopInventory();
   }

   /** Clicks every filled slot of whatever menu {@code player} has open, reopening {@code reopen} after each click. */
   private void clickEverything(PlayerMock player, Runnable reopen, List<Integer> skip) {
      reopen.run();
      int size = this.top(player).getSize();
      for (int slot = 0; slot < size; slot++) {
         reopen.run();
         if (skip.contains(slot) || this.top(player).getItem(slot) == null) {
            continue;
         }
         for (ClickType type : List.of(ClickType.LEFT, ClickType.RIGHT)) {
            reopen.run();
            if (this.top(player).getHolder() instanceof Menu) {
               player.simulateInventoryClick(player.getOpenInventory(), type, slot);
               this.tick(2);
            }
         }
      }
   }

   @Test
   void noTeamMenuWorks() {
      TeamMenus.open(this.owner);
      InventoryHolder holder = this.top(this.owner).getHolder();
      assertInstanceOf(Menu.class, holder);
      // create (slot 11) starts a chat prompt; everything else opens sub-menus
      this.clickEverything(this.owner, () -> TeamMenus.open(this.owner), List.of());
      assertTrue(this.errors.isEmpty(), String.valueOf(this.errors));
   }

   @Test
   void hubAndSubMenusWork() {
      this.teams.create(this.owner, "Wolves", "WLF");
      this.teams.invite(this.owner, this.member);
      this.teams.accept(this.member, null);
      Team team = this.teams.teamOf(this.owner.getUniqueId());
      assertNotNull(team);
      team.bank(50_000);
      this.teams.create(this.server.addPlayer("Other"), "Bears", "BRS");

      // Skip disband/leave (40) so the team survives, and home (20): the test server's teleportAsync returns null.
      this.clickEverything(this.owner, () -> TeamMenus.open(this.owner), List.of(20, 40));
      assertNotNull(this.teams.teamOf(this.owner.getUniqueId()), "team still exists");
      this.clickEverything(this.member, () -> TeamMenus.open(this.member), List.of(20, 40));
      assertTrue(this.errors.isEmpty(), String.valueOf(this.errors));
   }

   @Test
   void everySubMenuRenders() {
      this.teams.create(this.owner, "Wolves", "WLF");
      this.teams.invite(this.owner, this.member);
      this.teams.accept(this.member, null);
      int[] hubButtons = {19, 22, 23, 24, 25, 32};
      for (int button : hubButtons) {
         // open the sub-menu from the hub, then click everything inside it
         Runnable openSub = () -> {
            TeamMenus.open(this.owner);
            this.owner.simulateInventoryClick(this.owner.getOpenInventory(), ClickType.LEFT, button);
            this.tick(1);
         };
         TeamMenus.open(this.owner);
         Class<?> hub = this.top(this.owner).getHolder().getClass();
         openSub.run();
         assertTrue(this.top(this.owner).getHolder() instanceof Menu && this.top(this.owner).getHolder().getClass() != hub,
            "hub button " + button + " should open another menu, got " + this.top(this.owner).getHolder());
         this.clickEverything(this.owner, openSub, List.of());
      }
      assertNotNull(this.teams.teamOf(this.owner.getUniqueId()));
      assertTrue(this.errors.isEmpty(), String.valueOf(this.errors));
   }
}
