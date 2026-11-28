package admingui.panel.suite;

import admingui.panel.gui.ConfirmMenu;
import admingui.panel.gui.ItemBuilder;
import admingui.panel.gui.PagedMenu;
import admingui.panel.text.Messages;
import java.util.List;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

public class WarpService {
   private final JavaPlugin plugin;
   private final SuiteData data;

   public WarpService(JavaPlugin var1, SuiteData var2) {
      this.plugin = var1;
      this.data = var2;
   }

   public void setWarp(Player var1, String var2) {
      if (!var1.isOp() && !var1.hasPermission("adminpanel.warps.admin")) {
         Messages.send(var1, "no-permission");
      } else {
         this.data.setWarp(var2, var1.getLocation());
         Messages.send(var1, "warps.set", "warp", var2);
      }
   }

   public void delWarp(Player var1, String var2) {
      if (!var1.isOp() && !var1.hasPermission("adminpanel.warps.admin")) {
         Messages.send(var1, "no-permission");
      } else {
         this.data.delWarp(var2);
         Messages.send(var1, "warps.deleted", "warp", var2);
      }
   }

   public void warp(Player var1, String var2) {
      Location var3 = this.data.getWarp(var2);
      if (var3 == null) {
         Messages.send(var1, "warps.not-found", "warp", var2);
      } else {
         admingui.panel.extras.Teleports.async(var1, var3).thenAccept(var4 -> {
            if (var4) {
               Messages.send(var1, "warps.teleported", "warp", var2);
            }
         });
      }
   }

   public void openGui(Player var1) {
      new WarpsMenu(var1).open();
   }

   private static boolean isAdmin(Player player) {
      return player.isOp() || player.hasPermission("adminpanel.warps.admin");
   }

   /** All warps. Click to teleport; admins shift-click to delete. */
   private final class WarpsMenu extends PagedMenu<String> {
      private WarpsMenu(Player viewer) {
         super(viewer, 6, Messages.get(viewer, "warps.menu.title"), null);
      }

      @Override
      protected List<String> entries() {
         return WarpService.this.data.listWarps().stream().sorted().toList();
      }

      @Override
      protected ItemStack icon(String warp) {
         Location location = WarpService.this.data.getWarp(warp);
         ItemBuilder builder = ItemBuilder.of(Material.ENDER_PEARL)
            .name(Messages.raw("warps.menu.icon-name"), "warp", warp)
            .lore(Messages.rawList("warps.menu.icon-lore"), "warp", warp,
               "world", location == null || location.getWorld() == null ? "?" : location.getWorld().getName(),
               "x", location == null ? "?" : String.valueOf(location.getBlockX()),
               "y", location == null ? "?" : String.valueOf(location.getBlockY()),
               "z", location == null ? "?" : String.valueOf(location.getBlockZ()));
         if (isAdmin(this.viewer)) {
            builder.lore(Messages.rawList("warps.menu.admin-lore"));
         }
         return builder.build();
      }

      @Override
      protected void onEntryClick(String warp, Click click) {
         if (click.shift() && isAdmin(this.viewer)) {
            ConfirmMenu.open(this.viewer, this.icon(warp), () -> {
               WarpService.this.delWarp(this.viewer, warp);
               new WarpsMenu(this.viewer).open();
            }, this::open);
         } else {
            this.close();
            WarpService.this.warp(this.viewer, warp);
         }
      }
   }
}
