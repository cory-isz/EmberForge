package admingui.panel.essentials;

import admingui.panel.text.Messages;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.EntityTargetLivingEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

/**
 * {@code /vanish}: hides staff from players without {@code adminpanel.vanish.see} (tab list, world and join/leave
 * messages). Mobs ignore vanished players, they don't trigger pressure plates or tripwires and, unless
 * {@code vanish.pick-up-items} is on, don't pick up items. Vanish is kept through a relog
 * ({@code vanish.keep-on-rejoin}).
 */
public final class VanishService implements Listener {
   private static VanishService instance;

   private final JavaPlugin plugin;
   private final EssentialsData data;
   private final Set<UUID> vanished = new HashSet<>();
   private BukkitTask actionBar;

   public VanishService(JavaPlugin plugin, EssentialsData data) {
      this.plugin = plugin;
      this.data = data;
      this.vanished.addAll(data.vanished());
      instance = this;
   }

   public static VanishService get() {
      return instance;
   }

   /** True if {@code viewer} shouldn't see {@code target} (target vanished, viewer can't see vanished players). */
   public static boolean hiddenFrom(CommandSender viewer, Player target) {
      VanishService vanish = instance;
      return vanish != null && vanish.isVanished(target) && !canSee(viewer, target);
   }

   private static boolean canSee(CommandSender viewer, Player target) {
      return !(viewer instanceof Player player) || player.getUniqueId().equals(target.getUniqueId())
         || player.hasPermission("adminpanel.vanish.see");
   }

   /** Vanished and the feature is on. */
   public boolean isVanished(Player player) {
      return Features.enabled(Features.Module.VANISH) && this.vanished.contains(player.getUniqueId());
   }

   public void start() {
      this.actionBar = Bukkit.getScheduler().runTaskTimer(this.plugin, () -> {
         if (!this.plugin.getConfig().getBoolean("vanish.action-bar", true)) {
            return;
         }
         for (Player player : Bukkit.getOnlinePlayers()) {
            if (this.isVanished(player)) {
               player.sendActionBar(Messages.get(player, "vanish.action-bar"));
            }
         }
      }, 40L, 40L);
      this.refreshAll();
   }

   public void shutdown() {
      if (this.actionBar != null) {
         this.actionBar.cancel();
      }
      // undo our hiding, so vanished players don't stay invisible while the plugin is off
      for (Player viewer : Bukkit.getOnlinePlayers()) {
         for (Player target : Bukkit.getOnlinePlayers()) {
            if (viewer != target) {
               viewer.showPlayer(this.plugin, target);
            }
         }
      }
      if (instance == this) {
         instance = null;
      }
   }

   /** Turns vanish on or off for {@code player}. Returns the new state. */
   public boolean toggle(Player player) {
      boolean on = !this.vanished.contains(player.getUniqueId());
      this.set(player, on);
      return on;
   }

   public void set(Player player, boolean on) {
      boolean changed = on ? this.vanished.add(player.getUniqueId()) : this.vanished.remove(player.getUniqueId());
      if (changed) {
         this.data.setVanished(this.vanished);
      }
      this.refresh(player);
      Messages.send(player, on ? "vanish.hidden" : "vanish.visible");
      if (changed) {
         for (Player staff : Bukkit.getOnlinePlayers()) {
            if (staff != player && staff.hasPermission("adminpanel.vanish.see")) {
               Messages.send(staff, on ? "vanish.staff-on" : "vanish.staff-off", "player", player.getName());
            }
         }
      }
   }

   /** Shows or hides everyone to everyone according to the current state (after a toggle or a config change). */
   public void refreshAll() {
      for (Player target : Bukkit.getOnlinePlayers()) {
         this.refresh(target);
      }
   }

   /** Shows or hides {@code target} to every other online player. */
   private void refresh(Player target) {
      for (Player viewer : Bukkit.getOnlinePlayers()) {
         this.apply(viewer, target);
      }
   }

   private void apply(Player viewer, Player target) {
      if (viewer.getUniqueId().equals(target.getUniqueId())) {
         return;
      }
      if (hiddenFrom(viewer, target)) {
         viewer.hidePlayer(this.plugin, target);
      } else {
         viewer.showPlayer(this.plugin, target);
      }
   }

   @EventHandler(priority = EventPriority.LOWEST)
   public void onJoin(PlayerJoinEvent event) {
      Player joined = event.getPlayer();
      if (!this.plugin.getConfig().getBoolean("vanish.keep-on-rejoin", true) && this.vanished.remove(joined.getUniqueId())) {
         this.data.setVanished(this.vanished);
      }
      for (Player other : Bukkit.getOnlinePlayers()) {
         this.apply(joined, other); // hide vanished players from the newcomer
         this.apply(other, joined); // hide the newcomer if they are vanished
      }
      if (this.isVanished(joined)) {
         Messages.send(joined, "vanish.still-on");
      }
   }

   @EventHandler(priority = EventPriority.HIGHEST)
   public void onJoinMessage(PlayerJoinEvent event) {
      if (this.isVanished(event.getPlayer()) && this.plugin.getConfig().getBoolean("vanish.hide-join-quit-messages", true)) {
         event.joinMessage(null);
      }
   }

   @EventHandler(priority = EventPriority.HIGHEST)
   public void onQuit(PlayerQuitEvent event) {
      if (this.isVanished(event.getPlayer()) && this.plugin.getConfig().getBoolean("vanish.hide-join-quit-messages", true)) {
         event.quitMessage(null);
      }
   }

   @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
   public void onTarget(EntityTargetLivingEntityEvent event) {
      if (event.getTarget() instanceof Player player && this.isVanished(player)) {
         event.setCancelled(true);
      }
   }

   @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
   public void onPickup(EntityPickupItemEvent event) {
      if (event.getEntity() instanceof Player player && this.isVanished(player)
         && !this.plugin.getConfig().getBoolean("vanish.pick-up-items", false)) {
         event.setCancelled(true);
      }
   }

   @EventHandler(priority = EventPriority.HIGH)
   public void onPhysical(PlayerInteractEvent event) {
      if (event.getAction() == Action.PHYSICAL && this.isVanished(event.getPlayer())) {
         event.setCancelled(true);
      }
   }
}
