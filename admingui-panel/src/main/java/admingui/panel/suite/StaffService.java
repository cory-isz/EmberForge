package admingui.panel.suite;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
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
   private final Set<UUID> staffChat = new HashSet<>();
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

   public void toggleStaffChat(Player var1) {
      if (!this.isStaff(var1)) {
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

   @EventHandler
   public void onChat(AsyncPlayerChatEvent var1) {
      Player var2 = var1.getPlayer();
      if (this.staffChat.contains(var2.getUniqueId())) {
         var1.setCancelled(true);
         String var3 = prefix() + color("&b" + var2.getName() + "&7: &f") + var1.getMessage();

         for (Player var5 : Bukkit.getOnlinePlayers()) {
            if (this.isStaff(var5) || this.staffChat.contains(var5.getUniqueId())) {
               var5.sendMessage(var3);
            }
         }

         Bukkit.getConsoleSender().sendMessage(var3);
      }
   }

   @EventHandler
   public void onQuit(PlayerQuitEvent var1) {
      this.staffMode.remove(var1.getPlayer().getUniqueId());
      this.staffChat.remove(var1.getPlayer().getUniqueId());
      this.watching.remove(var1.getPlayer().getUniqueId());
      this.savedGm.remove(var1.getPlayer().getUniqueId());
   }

   @EventHandler
   public void onJoin(PlayerJoinEvent var1) {
   }
}
