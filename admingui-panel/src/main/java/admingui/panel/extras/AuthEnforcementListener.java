package admingui.panel.extras;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.entity.HumanEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;

public final class AuthEnforcementListener implements Listener {
   private static final Set<String> ALLOWED_COMMANDS = Collections.unmodifiableSet(
      new HashSet<>(Arrays.asList("login", "register", "logout", "changepassword", "changepass"))
   );

   private boolean isAuthenticated(Player var1) {
      AuthManager var2 = ExtrasBootstrap.auth();
      return var2 == null || !var2.isEnabled() || var2.isAuthenticated(var1);
   }

   private boolean lock(Player var1) {
      return var1 != null && !this.isAuthenticated(var1);
   }

   @EventHandler(
      priority = EventPriority.HIGHEST,
      ignoreCancelled = true
   )
   public void onMove(PlayerMoveEvent var1) {
      if (this.lock(var1.getPlayer())) {
         Location var2 = var1.getFrom();
         Location var3 = var1.getTo();
         if (var2 != null && var3 != null) {
            if (var2.getX() != var3.getX() || var2.getY() != var3.getY() || var2.getZ() != var3.getZ()) {
               var1.setTo(var2);
            }
         }
      }
   }

   @EventHandler(
      priority = EventPriority.HIGHEST,
      ignoreCancelled = true
   )
   public void onChat(AsyncPlayerChatEvent var1) {
      if (this.lock(var1.getPlayer())) {
         var1.setCancelled(true);
      }
   }

   @EventHandler(
      priority = EventPriority.HIGHEST,
      ignoreCancelled = true
   )
   public void onCommand(PlayerCommandPreprocessEvent var1) {
      Player var2 = var1.getPlayer();
      if (this.lock(var2)) {
         String var3 = var1.getMessage();
         if (var3 != null && var3.startsWith("/")) {
            String[] var4 = var3.substring(1).trim().split("\\s+", 2);
            if (var4.length != 0 && !var4[0].isEmpty()) {
               String var5 = var4[0].toLowerCase(Locale.ROOT);
               int var6 = var5.lastIndexOf(58);
               if (var6 >= 0) {
                  var5 = var5.substring(var6 + 1);
               }

               if (!ALLOWED_COMMANDS.contains(var5)) {
                  var1.setCancelled(true);
                  var2.sendMessage("§cLogin or register before playing. Use §f/login <password> §cor §f/register <password> <password>§c.");
               }
            }
         }
      }
   }

   @EventHandler(
      priority = EventPriority.HIGHEST,
      ignoreCancelled = true
   )
   public void onBlockBreak(BlockBreakEvent var1) {
      if (this.lock(var1.getPlayer())) {
         var1.setCancelled(true);
      }
   }

   @EventHandler(
      priority = EventPriority.HIGHEST,
      ignoreCancelled = true
   )
   public void onBlockPlace(BlockPlaceEvent var1) {
      if (this.lock(var1.getPlayer())) {
         var1.setCancelled(true);
      }
   }

   @EventHandler(
      priority = EventPriority.HIGHEST,
      ignoreCancelled = true
   )
   public void onInteract(PlayerInteractEvent var1) {
      if (this.lock(var1.getPlayer())) {
         var1.setCancelled(true);
      }
   }

   @EventHandler(
      priority = EventPriority.HIGHEST,
      ignoreCancelled = true
   )
   public void onInteractEntity(PlayerInteractEntityEvent var1) {
      if (this.lock(var1.getPlayer())) {
         var1.setCancelled(true);
      }
   }

   @EventHandler(
      priority = EventPriority.HIGHEST,
      ignoreCancelled = true
   )
   public void onInventoryOpen(InventoryOpenEvent var1) {
      HumanEntity var2 = var1.getPlayer();
      if (var2 instanceof Player && this.lock((Player)var2)) {
         var1.setCancelled(true);
      }
   }

   @EventHandler(
      priority = EventPriority.HIGHEST,
      ignoreCancelled = true
   )
   public void onInventoryClick(InventoryClickEvent var1) {
      HumanEntity var2 = var1.getWhoClicked();
      if (var2 instanceof Player && this.lock((Player)var2)) {
         var1.setCancelled(true);
      }
   }

   @EventHandler(
      priority = EventPriority.HIGHEST,
      ignoreCancelled = true
   )
   public void onInventoryDrag(InventoryDragEvent var1) {
      HumanEntity var2 = var1.getWhoClicked();
      if (var2 instanceof Player && this.lock((Player)var2)) {
         var1.setCancelled(true);
      }
   }

   @EventHandler(
      priority = EventPriority.HIGHEST,
      ignoreCancelled = true
   )
   public void onDrop(PlayerDropItemEvent var1) {
      if (this.lock(var1.getPlayer())) {
         var1.setCancelled(true);
      }
   }

   @EventHandler(
      priority = EventPriority.HIGHEST,
      ignoreCancelled = true
   )
   public void onPickup(EntityPickupItemEvent var1) {
      Entity var2 = var1.getEntity();
      if (var2 instanceof Player && this.lock((Player)var2)) {
         var1.setCancelled(true);
      }
   }

   @EventHandler(
      priority = EventPriority.HIGHEST,
      ignoreCancelled = true
   )
   public void onConsume(PlayerItemConsumeEvent var1) {
      if (this.lock(var1.getPlayer())) {
         var1.setCancelled(true);
      }
   }

   @EventHandler(
      priority = EventPriority.HIGHEST,
      ignoreCancelled = true
   )
   public void onSwap(PlayerSwapHandItemsEvent var1) {
      if (this.lock(var1.getPlayer())) {
         var1.setCancelled(true);
      }
   }

   @EventHandler(
      priority = EventPriority.HIGHEST,
      ignoreCancelled = true
   )
   public void onUnauthenticatedCombat(EntityDamageByEntityEvent var1) {
      Entity var2 = var1.getDamager();
      Entity var3 = var1.getEntity();
      if (var2 instanceof Player && this.lock((Player)var2)) {
         var1.setCancelled(true);
      } else {
         if (var2 instanceof Projectile) {
            Object var4 = ((Projectile)var2).getShooter();
            if (var4 instanceof Player && this.lock((Player)var4)) {
               var1.setCancelled(true);
               return;
            }
         }

         if (var3 instanceof Player && this.lock((Player)var3)) {
            var1.setCancelled(true);
         }
      }
   }
}
