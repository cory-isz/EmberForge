package admingui.panel.extras;

import java.util.List;
import admingui.panel.admin.AdminMenu;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

public class MainMenuInjector implements Listener {
   // AdminGUIPanel's buttons in the admin panel; the layout lives in AdminMenu
   public static final int SLOT_NAME_COLOR = AdminMenu.SLOT_NAME_COLOR;
   public static final int SLOT_RANKS = AdminMenu.SLOT_RANKS;
   public static final int SLOT_RTP = AdminMenu.SLOT_RTP;
   public static final int SLOT_LOBBY = AdminMenu.SLOT_LOBBY;
   private final CombinedPlugin plugin;

   public MainMenuInjector(CombinedPlugin var1) {
      this.plugin = var1;
   }

   private boolean isOriginalMain(Inventory var1) {
      if (var1 == null) {
         return false;
      } else {
         InventoryHolder var2 = var1.getHolder();
         return var2 instanceof AdminMenu;
      }
   }

   private static ItemStack button(Material var1, String var2, List<String> var3) {
      ItemStack var4 = new ItemStack(var1);
      ItemMeta var5 = var4.getItemMeta();
      var5.setDisplayName(CombinedPlugin.color(var2));
      var5.setLore(var3.stream().map(CombinedPlugin::color).toList());
      var4.setItemMeta(var5);
      return var4;
   }

   /** Adds the name color, ranks, RTP and lobby buttons to the admin panel. */
   public static void decorate(Inventory var2, Player viewer) {
      CombinedPlugin plugin = CombinedPlugin.getExtras();
      var2.setItem(SLOT_NAME_COLOR, button(Material.NAME_TAG, "&b&lName Color", List.of("&7Change your chat & tab name color", "&eClick to open")));
      var2.setItem(SLOT_RANKS, button(Material.GOLDEN_HELMET, "&d&lRanks", List.of("&7Edit player ranks", "&7Admin GUI Panel hierarchy", "&eClick to open")));
      var2.setItem(SLOT_RTP, button(Material.ENDER_PEARL, "&b&lRTP", List.of("&7Random teleport", "&f/rtp")));
      var2.setItem(SLOT_LOBBY, button(Material.COMPASS, "&e&lLobby", List.of("&7Teleport to lobby", "&f/lobby", "&7Staff: /setlobby")));
   }

   @EventHandler(
      priority = EventPriority.HIGH
   )
   public void onClick(InventoryClickEvent var1) {
      if (var1.getWhoClicked() instanceof Player var2) {
         Inventory var6 = var1.getInventory();
         if (this.isOriginalMain(var6)) {
            int var4 = var1.getRawSlot();
            if (var4 == SLOT_NAME_COLOR || var4 == SLOT_RANKS || var4 == SLOT_RTP || var4 == SLOT_LOBBY) {
               var1.setCancelled(true);
               if (var4 == SLOT_NAME_COLOR) {
                  if (!var2.hasPermission("adminpanel.namecolor") && !var2.isOp()) {
                     var2.sendMessage(this.plugin.prefix() + CombinedPlugin.color("&cNo permission."));
                     return;
                  }

                  NameColorGui.open(var2, this.plugin);
               } else if (var4 == SLOT_RANKS) {
                  if (!var2.hasPermission("adminpanel.ranks") && !var2.isOp()) {
                     var2.sendMessage(this.plugin.prefix() + CombinedPlugin.color("&cNo permission."));
                     return;
                  }

                  RankGui.openPlayerList(var2, this.plugin);
               } else if (var4 == SLOT_RTP) {
                  var2.closeInventory();
                  if (this.plugin.extras() != null) {
                     this.plugin.extras().rtpGui(var2);
                  }
               } else if (var4 == SLOT_LOBBY) {
                  var2.closeInventory();
                  var2.performCommand("lobby");
               }
            }
         }
      }
   }
}
