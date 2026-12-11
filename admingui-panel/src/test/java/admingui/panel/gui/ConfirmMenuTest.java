package admingui.panel.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;

import admingui.panel.TestServer;
import org.bukkit.event.inventory.ClickType;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

class ConfirmMenuTest extends TestServer {
   /** Two fast clicks on "confirm" (before the menu has closed) must only confirm once. */
   @Test
   void doubleClickConfirmsOnce() {
      PlayerMock player = this.server.addPlayer("Clicker");
      int[] runs = {0};
      ConfirmMenu.open(player, null, () -> runs[0]++, null);
      player.simulateInventoryClick(player.getOpenInventory(), ClickType.LEFT, 11);
      player.simulateInventoryClick(player.getOpenInventory(), ClickType.LEFT, 11);
      assertEquals(1, runs[0]);
   }
}
