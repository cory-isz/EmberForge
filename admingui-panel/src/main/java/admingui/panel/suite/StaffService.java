package admingui.panel.suite;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import admingui.panel.essentials.Features;
import admingui.panel.text.Messages;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

public class StaffService implements Listener {
   private final JavaPlugin plugin;
   private final SuiteData data;
   private final Set<UUID> staffMode = new HashSet<>();
   private final Set<UUID> staffChat = java.util.concurrent.ConcurrentHashMap.newKeySet();
   private final Set<UUID> watching = new HashSet<>();
   private final Map<UUID, GameMode> savedGm = new HashMap<>();

   public StaffService(JavaPlugin var1, SuiteData var2) {
      this.plugin = var1;
      this.data = var2;
   }

   public static String color(String var0) {
      return var0 == null ? "" : var0.replace('&', '§');
   }

   public static String prefix() {
      return color("&8[&bStaff&8] &r");
   }

   public boolean isStaff(Player var1) {
      return var1.isOp() || var1.hasPermission("adminpanel.staff") || var1.hasPermission("adminpanel.admin");
   }

   /** Staff, or anyone given adminpanel.staffchat (e.g. helpers). */
   public boolean canStaffChat(Player var1) {
      return this.isStaff(var1) || var1.hasPermission("adminpanel.staffchat");
   }

   /** Sends one message to staff chat (and the console). */
   public void sendStaffChat(Player from, String message) {
      if (!this.canStaffChat(from)) {
         from.sendMessage(prefix() + color("&cNo permission."));
         return;
      }
      var line = Messages.get("staffchat.format", "player", from.getName(), "message", message);
      for (Player p : Bukkit.getOnlinePlayers()) {
         if (this.canStaffChat(p)) {
            p.sendMessage(line);
         }
      }
      Bukkit.getConsoleSender().sendMessage(line);
   }

   public boolean inStaffMode(Player var1) {
      return this.staffMode.contains(var1.getUniqueId());
   }

   public boolean inStaffChat(Player var1) {
      return this.staffChat.contains(var1.getUniqueId());
   }

   public void toggleStaffMode(Player var1) {
      if (!this.isStaff(var1)) {
         var1.sendMessage(prefix() + color("&cNo permission."));
      } else {
         UUID var2 = var1.getUniqueId();
         if (this.staffMode.contains(var2)) {
            this.staffMode.remove(var2);
            var1.removePotionEffect(PotionEffectType.INVISIBILITY);
            GameMode var3 = this.savedGm.remove(var2);
            if (var3 != null) {
               var1.setGameMode(var3);
            }

            var1.setAllowFlight(var1.getGameMode() == GameMode.CREATIVE || var1.getGameMode() == GameMode.SPECTATOR);
            dropStaffAdvantages(var1);
            var1.sendMessage(prefix() + color("&eStaff mode &cOFF"));
            Bukkit.broadcast(prefix() + color("&f" + var1.getName() + " &7left staff mode."), "adminpanel.staff");
         } else {
            this.staffMode.add(var2);
            this.savedGm.put(var2, var1.getGameMode());
            var1.setGameMode(GameMode.SPECTATOR);

            try {
               var1.addPotionEffect(new PotionEffect(PotionEffectType.INVISIBILITY, 999999, 0, false, false));
            } catch (Throwable var4) {
            }

            var1.sendMessage(prefix() + color("&eStaff mode &aON"));
            Bukkit.broadcast(prefix() + color("&f" + var1.getName() + " &7entered staff mode."), "adminpanel.staff");
         }
      }
   }

   /** Turns off god mode and resets fly and walk speed, so nothing from staff mode carries over. */
   private static void dropStaffAdvantages(Player player) {
      if (admingui.panel.admin.Tools.god(player)) {
         admingui.panel.admin.Tools.toggleGod(player);
      }
      try {
         player.setFlySpeed(0.1F);
         player.setWalkSpeed(0.2F);
      } catch (UnsupportedOperationException ignored) {
         // test servers don't support speeds
      }
   }

   public void toggleStaffChat(Player var1) {
      if (!this.canStaffChat(var1)) {
         var1.sendMessage(prefix() + color("&cNo permission."));
      } else {
         if (this.staffChat.contains(var1.getUniqueId())) {
            this.staffChat.remove(var1.getUniqueId());
            var1.sendMessage(prefix() + color("&eStaff chat &cOFF"));
         } else {
            this.staffChat.add(var1.getUniqueId());
            var1.sendMessage(prefix() + color("&eStaff chat &aON"));
         }
      }
   }

   public void watch(Player var1, Player var2) {
      if (!this.isStaff(var1)) {
         var1.sendMessage(prefix() + color("&cNo permission."));
      } else {
         this.watching.add(var1.getUniqueId());
         var1.setGameMode(GameMode.SPECTATOR);
         var1.setSpectatorTarget(var2);
         var1.sendMessage(prefix() + color("&aWatching &f" + var2.getName()));
      }
   }

   public void invsee(Player var1, Player var2) {
      if (!this.isStaff(var1)) {
         var1.sendMessage(prefix() + color("&cNo permission."));
      } else {
         var1.openInventory(var2.getInventory());
         var1.sendMessage(prefix() + color("&aOpened inventory of &f" + var2.getName()));
      }
   }

   public void invseeEnder(Player var1, Player var2) {
      if (this.isStaff(var1)) {
         var1.openInventory(var2.getEnderChest());
      }
   }

   @EventHandler(ignoreCancelled = true)
   public void onChat(AsyncPlayerChatEvent var1) {
      Player var2 = var1.getPlayer();
      if (this.staffChat.contains(var2.getUniqueId()) && Features.enabled(Features.Module.STAFFCHAT)) {
         var1.setCancelled(true);
         this.sendStaffChat(var2, var1.getMessage());
      }
   }

   @EventHandler
   public void onQuit(PlayerQuitEvent var1) {
      Player quitter = var1.getPlayer();
      if (this.staffMode.remove(quitter.getUniqueId())) {
         // leave them as they were before staff mode, not stuck in spectator
         quitter.removePotionEffect(PotionEffectType.INVISIBILITY);
         GameMode before = this.savedGm.get(quitter.getUniqueId());
         if (before != null) {
            quitter.setGameMode(before);
         }
         quitter.setAllowFlight(quitter.getGameMode() == GameMode.CREATIVE || quitter.getGameMode() == GameMode.SPECTATOR);
         dropStaffAdvantages(quitter);
      }
      this.staffChat.remove(var1.getPlayer().getUniqueId());
      this.watching.remove(var1.getPlayer().getUniqueId());
      this.savedGm.remove(var1.getPlayer().getUniqueId());
   }

   @EventHandler
   public void onJoin(PlayerJoinEvent var1) {
   }
}
