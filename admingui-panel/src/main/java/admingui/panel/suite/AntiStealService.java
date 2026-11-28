package admingui.panel.suite;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.Chest;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.plugin.java.JavaPlugin;

public class AntiStealService implements Listener {
   private final JavaPlugin plugin;
   private final SuiteData data;
   private final Map<UUID, String> pendingPin = new HashMap<>();
   private final Map<UUID, Boolean> claimMode = new HashMap<>();

   public AntiStealService(JavaPlugin var1, SuiteData var2) {
      this.plugin = var1;
      this.data = var2;
   }

   public void setPin(Player var1, String var2) {
      if (var2 != null && var2.length() >= 4) {
         this.data.setPin(var1.getUniqueId(), var2);
         var1.sendMessage(StaffService.prefix() + StaffService.color("&aPIN set. Use &f/steal unlock <pin> &abefore opening protected chests."));
      } else {
         var1.sendMessage(StaffService.prefix() + StaffService.color("&cPIN must be at least 4 characters."));
      }
   }

   public void unlock(Player var1, String var2) {
      String var3 = this.data.getPin(var1.getUniqueId());
      if (var3 == null) {
         var1.sendMessage(StaffService.prefix() + StaffService.color("&eNo PIN. &f/steal setpin <pin>"));
      } else if (!var3.equals(var2)) {
         var1.sendMessage(StaffService.prefix() + StaffService.color("&cWrong PIN."));
      } else {
         this.pendingPin.put(var1.getUniqueId(), var2);
         var1.sendMessage(StaffService.prefix() + StaffService.color("&aUnlocked for 60s."));
         this.plugin.getServer().getScheduler().runTaskLater(this.plugin, () -> this.pendingPin.remove(var1.getUniqueId()), 1200L);
      }
   }

   public void clearPin(Player var1) {
      this.data.clearPin(var1.getUniqueId());
      this.pendingPin.remove(var1.getUniqueId());
      var1.sendMessage(StaffService.prefix() + StaffService.color("&aPIN cleared."));
   }

   public void toggleClaim(Player var1) {
      boolean var2 = !this.claimMode.getOrDefault(var1.getUniqueId(), false);
      this.claimMode.put(var1.getUniqueId(), var2);
      var1.sendMessage(StaffService.prefix() + StaffService.color(var2 ? "&aClaim mode ON — punch a chest to protect it." : "&eClaim mode OFF"));
   }

   private String key(Block var1) {
      return var1.getWorld().getName() + ";" + var1.getX() + ";" + var1.getY() + ";" + var1.getZ();
   }

   @EventHandler(
      priority = EventPriority.HIGH,
      ignoreCancelled = true
   )
   public void onInteract(PlayerInteractEvent var1) {
      if (var1.getClickedBlock() != null) {
         Block var2 = var1.getClickedBlock();
         if (var2.getType() == Material.CHEST || var2.getType() == Material.TRAPPED_CHEST || var2.getType() == Material.BARREL) {
            Player var3 = var1.getPlayer();
            if (this.claimMode.getOrDefault(var3.getUniqueId(), false) && var1.getAction().name().contains("LEFT")) {
               this.data.setChestOwner(this.key(var2), var3.getUniqueId());
               this.claimMode.put(var3.getUniqueId(), false);
               var3.sendMessage(StaffService.prefix() + StaffService.color("&aChest protected as yours."));
               var1.setCancelled(true);
            }
         }
      }
   }

   @EventHandler(
      priority = EventPriority.HIGH,
      ignoreCancelled = true
   )
   public void onOpen(InventoryOpenEvent var1) {
      if (var1.getPlayer() instanceof Player var2) {
         if (var1.getInventory().getHolder() instanceof Chest var4) {
            Block var5 = var4.getBlock();
            UUID var6 = this.data.getChestOwner(this.key(var5));
            if (var6 != null) {
               if (!var6.equals(var2.getUniqueId())) {
                  if (!var2.isOp() && !var2.hasPermission("adminpanel.antisteal.bypass")) {
                     if (!this.pendingPin.containsKey(var2.getUniqueId())) {
                        var1.setCancelled(true);
                        var2.sendMessage(
                           StaffService.prefix() + StaffService.color("&cThis chest is protected. Owner only (or &f/steal unlock <pin>&c if staff).")
                        );

                        for (Player var8 : Bukkit.getOnlinePlayers()) {
                           if (var8.hasPermission("adminpanel.staff")) {
                              var8.sendMessage(StaffService.prefix() + StaffService.color("&e" + var2.getName() + " &7tried to open a protected chest."));
                           }
                        }
                     }
                  }
               }
            }
         }
      }
   }

   @EventHandler(
      priority = EventPriority.HIGH,
      ignoreCancelled = true
   )
   public void onBreak(BlockBreakEvent var1) {
      Block var2 = var1.getBlock();
      if (var2.getType() == Material.CHEST || var2.getType() == Material.TRAPPED_CHEST || var2.getType() == Material.BARREL) {
         UUID var3 = this.data.getChestOwner(this.key(var2));
         if (var3 != null) {
            Player var4 = var1.getPlayer();
            if (!var3.equals(var4.getUniqueId()) && !var4.isOp() && !var4.hasPermission("adminpanel.antisteal.bypass")) {
               var1.setCancelled(true);
               var4.sendMessage(StaffService.prefix() + StaffService.color("&cProtected chest."));
            } else {
               this.data.clearChestOwner(this.key(var2));
            }
         }
      }
   }
}
