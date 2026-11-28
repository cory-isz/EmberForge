package admingui.panel.economy;

import static org.junit.jupiter.api.Assertions.assertTrue;

import admingui.panel.TestServer;
import admingui.panel.gui.Menu;
import admingui.panel.hooks.VaultHook;
import admingui.panel.rewards.DailyRewards;
import admingui.panel.rewards.ProgressStore;
import admingui.panel.rewards.QuestService;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import org.bukkit.event.inventory.ClickType;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

/** Clicks every slot (left, right, shift) in the shop, daily and quest menus and fails on any logged error. */
class MenuClickTest extends TestServer {
   @Test
   void everyButtonWorks() {
      List<String> errors = new ArrayList<>();
      this.plugin.getLogger().addHandler(new Handler() {
         @Override
         public void publish(LogRecord record) {
            if (record.getLevel().intValue() >= Level.WARNING.intValue()) {
               errors.add(record.getMessage() + " " + record.getThrown());
            }
         }

         @Override
         public void flush() {
         }

         @Override
         public void close() {
         }
      });
      EconomyStore economy = new EconomyStore(this.plugin);
      economy.start();
      VaultHook.reset();
      ShopService shop = new ShopService(this.plugin);
      shop.start();
      ProgressStore progress = new ProgressStore(this.plugin);
      progress.start();
      DailyRewards daily = new DailyRewards(this.plugin, progress);
      daily.reload();
      QuestService quests = new QuestService(this.plugin, progress);
      quests.reload();
      PlayerMock player = this.server.addPlayer("Clicker");
      economy.ensureAccount(player);
      economy.set(player.getUniqueId(), 100000);

      List<Runnable> openers = new ArrayList<>();
      openers.add(() -> shop.openShop(player));
      for (String category : shop.categories().keySet()) {
         openers.add(() -> shop.openCategory(player, category));
      }
      openers.add(() -> daily.open(player));
      openers.add(() -> quests.open(player));

      for (Runnable open : openers) {
         open.run();
         int size = player.getOpenInventory().getTopInventory().getSize();
         for (int slot = 0; slot < size; slot++) {
            for (ClickType type : List.of(ClickType.LEFT, ClickType.RIGHT, ClickType.SHIFT_LEFT, ClickType.SHIFT_RIGHT)) {
               open.run();
               if (player.getOpenInventory().getTopInventory().getHolder() instanceof Menu) {
                  player.simulateInventoryClick(player.getOpenInventory(), type, slot);
                  this.tick(1);
               }
            }
         }
      }
      economy.shutdown();
      VaultHook.reset();
      assertTrue(errors.isEmpty(), String.valueOf(errors));
   }
}
