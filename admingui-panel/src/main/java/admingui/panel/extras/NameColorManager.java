package admingui.panel.extras;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;

public class NameColorManager implements Listener {
   private final CombinedPlugin plugin;
   private final DataStore data;
   private final Map<UUID, String> teamNames = new HashMap<>();

   public NameColorManager(CombinedPlugin var1, DataStore var2) {
      this.plugin = var1;
      this.data = var2;

      try {
         JavaPlugin var3 = CombinedPlugin.hostPlugin();
         if (var3 == null) {
            var3 = ExtrasBootstrap.host();
         }

         if (var3 != null) {
            Bukkit.getScheduler().runTaskTimer(var3, () -> {
               for (Player var2x : Bukkit.getOnlinePlayers()) {
                  this.applyNameStyle(var2x);
               }
            }, 40L, 100L);
         }
      } catch (Throwable var4) {
      }
   }

   public boolean isEnabled() {
      return this.plugin.getConfig().getBoolean("name-color.enabled", true);
   }

   public String getColor(Player var1) {
      if (var1 == null) {
         return "&f";
      } else {
         String var2 = this.data.getNameColor(var1.getUniqueId());
         return var2 != null && !var2.isBlank() ? var2 : "&f";
      }
   }

   public void setColor(Player var1, String var2) {
      if (var1 != null) {
         if (var2 == null || var2.isEmpty()) {
            var2 = "&f";
         }

         var2 = var2.replace('§', '&');
         if (!var2.startsWith("&") && var2.length() == 1) {
            var2 = "&" + var2;
         }

         this.data.setNameColor(var1.getUniqueId(), var2);
         this.applyNameStyle(var1);
         JavaPlugin var3 = CombinedPlugin.hostPlugin();
         if (var3 == null) {
            var3 = ExtrasBootstrap.host();
         }

         if (var3 != null) {
            for (long var7 : new long[]{5L, 20L, 60L}) {
               Bukkit.getScheduler().runTaskLater(var3, () -> {
                  if (var1.isOnline()) {
                     this.applyNameStyle(var1);
                  }
               }, var7);
            }
         }

         var1.sendMessage(this.plugin.prefix() + CombinedPlugin.color("&aName color set: " + var2 + var1.getName()));
      }
   }

   public void applyNameStyle(Player var1) {
      if (var1 != null && var1.isOnline() && this.isEnabled()) {
         String var2 = this.getColor(var1);
         String var3 = CombinedPlugin.color(var2);
         String var4 = "";

         try {
            if (this.plugin.ranks() != null && this.plugin.ranks().isEnabled()) {
               var4 = this.plugin.ranks().display(this.plugin.ranks().getRank(var1.getUniqueId())) + " ";
            }
         } catch (Throwable var8) {
         }

         String var5 = var4 + var3 + var1.getName() + ChatColor.RESET;

         try {
            // TAB owns the tab list when it's installed
            if (this.plugin.getConfig().getBoolean("name-color.apply-to-tab", true) && !RankManager.tabInstalled()) {
               var1.setPlayerListName(var5);
            }

            // no rank in the display name: chat adds the rank itself (here, or LPC from the LuckPerms prefix)
            var1.setDisplayName(var3 + var1.getName() + ChatColor.RESET);
         } catch (Throwable var7) {
         }

         if (!RankManager.tabInstalled()) {
            this.applyTeam(var1, var4, var2);
         }
      }
   }

   public void applyAll(Player var1) {
      this.applyNameStyle(var1);
   }

   private void applyTeam(Player var1, String var2, String var3) {
      try {
         Scoreboard var4 = Bukkit.getScoreboardManager().getMainScoreboard();
         String var5 = this.teamNames.computeIfAbsent(var1.getUniqueId(), var0 -> ("cnc" + var0.toString().replace("-", "")).substring(0, 16));
         Team var6 = var4.getTeam(var5);
         if (var6 == null) {
            try {
               var6 = var4.registerNewTeam(var5);
            } catch (IllegalArgumentException var11) {
               var6 = var4.getTeam(var5);
            }
         }

         if (var6 == null) {
            return;
         }

         String var7 = CombinedPlugin.color(var2 + var3);
         if (var7.length() > 64) {
            var7 = var7.substring(0, 64);
         }

         var6.setPrefix(var7);

         try {
            ChatColor var8 = this.chatColorFromCode(var3);
            if (var8 != null) {
               var6.setColor(var8);
            }
         } catch (Throwable var10) {
         }

         for (Team var9 : var4.getTeams()) {
            if (var9 != var6 && var9.hasEntry(var1.getName())) {
               var9.removeEntry(var1.getName());
            }
         }

         if (!var6.hasEntry(var1.getName())) {
            var6.addEntry(var1.getName());
         }

         if (var1.getScoreboard() != var4) {
            var1.setScoreboard(var4);
         }
      } catch (Throwable var12) {
      }
   }

   private ChatColor chatColorFromCode(String var1) {
      if (var1 != null && !var1.isEmpty()) {
         char var2 = var1.replace("&", "").replace("§", "").charAt(0);
         return ChatColor.getByChar(var2);
      } else {
         return ChatColor.WHITE;
      }
   }

   @EventHandler(
      priority = EventPriority.MONITOR
   )
   public void onJoin(PlayerJoinEvent var1) {
      JavaPlugin var2 = CombinedPlugin.hostPlugin();
      if (var2 == null) {
         var2 = ExtrasBootstrap.host();
      }

      if (var2 != null) {
         Bukkit.getScheduler().runTaskLater(var2, () -> this.applyNameStyle(var1.getPlayer()), 15L);
         Bukkit.getScheduler().runTaskLater(var2, () -> this.applyNameStyle(var1.getPlayer()), 60L);
      }
   }

   @EventHandler
   public void onRespawn(PlayerRespawnEvent var1) {
      JavaPlugin var2 = CombinedPlugin.hostPlugin();
      if (var2 == null) {
         var2 = ExtrasBootstrap.host();
      }

      if (var2 != null) {
         Bukkit.getScheduler().runTaskLater(var2, () -> this.applyNameStyle(var1.getPlayer()), 5L);
      }
   }

   @EventHandler
   public void onQuit(PlayerQuitEvent var1) {
      UUID var2 = var1.getPlayer().getUniqueId();
      String var3 = this.teamNames.remove(var2);
      if (var3 != null) {
         try {
            Team var4 = Bukkit.getScoreboardManager().getMainScoreboard().getTeam(var3);
            if (var4 != null) {
               var4.removeEntry(var1.getPlayer().getName());
               var4.unregister();
            }
         } catch (Throwable var5) {
         }
      }
   }

   @EventHandler(
      priority = EventPriority.HIGHEST,
      ignoreCancelled = true
   )
   public void onChat(AsyncPlayerChatEvent var1) {
      // LPC formats chat (with the LuckPerms prefix) when it's installed
      if (this.isEnabled() && !RankManager.lpcInstalled()) {
         if (this.plugin.getConfig().getBoolean("name-color.apply-to-chat", true)) {
            Player var2 = var1.getPlayer();
            String var3 = this.getColor(var2);
            String var4 = CombinedPlugin.color(var3);
            String var5 = "";

            try {
               if (this.plugin.ranks() != null && this.plugin.ranks().isEnabled()) {
                  var5 = this.plugin.ranks().display(this.plugin.ranks().getRank(var2.getUniqueId())) + " ";
               }
            } catch (Throwable var7) {
            }

            var1.setFormat(var5 + var4 + "%1$s" + ChatColor.RESET + ChatColor.GRAY + ": " + ChatColor.WHITE + "%2$s");
         }
      }
   }
}
