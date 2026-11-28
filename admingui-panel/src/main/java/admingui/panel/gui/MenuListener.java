package admingui.panel.gui;

import java.util.logging.Level;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.plugin.java.JavaPlugin;

/** Routes clicks to {@link Menu}s and stops players moving items into or out of them. Register once. */
public final class MenuListener implements Listener {
   private static JavaPlugin plugin;

   private MenuListener() {
   }

   public static void register(JavaPlugin owner) {
      // Register once per plugin instance (a /reload or a test server creates a new one).
      if (plugin != owner) {
         plugin = owner;
         Bukkit.getPluginManager().registerEvents(new MenuListener(), owner);
      }
   }

   static JavaPlugin plugin() {
      return plugin;
   }

   @EventHandler(priority = EventPriority.LOWEST)
   public void onClick(InventoryClickEvent event) {
      if (!(event.getView().getTopInventory().getHolder() instanceof Menu menu)) {
         return;
      }

      // Cancel everything, including shift-clicks and number keys from the player's own inventory.
      event.setCancelled(true);
      if (!(event.getWhoClicked() instanceof Player player) || event.getClickedInventory() != menu.getInventory()) {
         return;
      }

      try {
         menu.handleClick(new Menu.Click(player, event.getSlot(), event.getClick()));
      } catch (Throwable error) {
         plugin.getLogger().log(Level.WARNING, "Menu click failed in " + menu.getClass().getSimpleName(), error);
      }
   }

   @EventHandler(priority = EventPriority.LOWEST)
   public void onDrag(InventoryDragEvent event) {
      if (event.getView().getTopInventory().getHolder() instanceof Menu) {
         event.setCancelled(true);
      }
   }

   @EventHandler
   public void onClose(InventoryCloseEvent event) {
      if (event.getInventory().getHolder() instanceof Menu menu) {
         try {
            menu.handleClose();
         } catch (Throwable error) {
            plugin.getLogger().log(Level.WARNING, "Menu close failed in " + menu.getClass().getSimpleName(), error);
         }
      }
   }
}
