package admingui.panel.extras;

import admingui.panel.text.Messages;
import admingui.panel.text.Text;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;
import org.bukkit.scoreboard.Team.Option;
import org.bukkit.scoreboard.Team.OptionStatus;

/**
 * Ranks from config.yml: {@code ranks.enabled}, {@code ranks.hierarchy} (highest first) and {@code ranks.display}.
 *
 * With LuckPerms installed, LuckPerms is where ranks live: a rank change edits the player's LuckPerms groups and
 * prefix through the LuckPerms API (see {@link LuckPermsRanks}), and the player's rank is read back from their groups.
 * Without LuckPerms the rank is only stored in AdminGUIPanel's own data.
 */
public class RankManager {
   private final CombinedPlugin plugin;
   private final DataStore data;
   /** Players with a rank change being saved, so two changes can't race each other. */
   private final Set<UUID> saving = new HashSet<>();

   public RankManager(CombinedPlugin var1, DataStore var2) {
      this.plugin = var1;
      this.data = var2;
   }

   public boolean isEnabled() {
      return this.plugin.getConfig().getBoolean("ranks.enabled", true);
   }

   /** Ranks from highest to lowest, exactly as listed in {@code ranks.hierarchy}. */
   public List<String> hierarchy() {
      return this.plugin.getConfig().getStringList("ranks.hierarchy").stream()
         .map(rank -> rank.trim().toLowerCase(Locale.ROOT))
         .filter(rank -> !rank.isEmpty())
         .distinct()
         .toList();
   }

   /** Position in the hierarchy, 0 = highest. Unknown ranks count as the lowest. */
   public int position(String var1) {
      int var2 = this.hierarchy().indexOf(this.normalize(var1));
      return var2 < 0 ? this.hierarchy().size() : var2;
   }

   /** The lowest configured rank, used when a player has none. */
   private String lowest() {
      List<String> hierarchy = this.hierarchy();
      return hierarchy.isEmpty() ? "member" : hierarchy.get(hierarchy.size() - 1);
   }

   public String normalize(String var1) {
      if (var1 == null) {
         return this.lowest();
      }
      String var2 = var1.trim().toLowerCase(Locale.ROOT).replace(' ', '-');
      var2 = var2.replaceAll("§[0-9a-fk-or]", "");
      var2 = var2.replaceAll("&[0-9a-fk-or]", "");
      var2 = var2.replaceAll("[^a-z0-9_-]", "");
      if (var2.isEmpty()) {
         return this.lowest();
      }
      List<String> hierarchy = this.hierarchy();
      if (hierarchy.contains(var2)) {
         return var2;
      }
      // short names people type, used only when the configured hierarchy has the long name
      String alias = switch (var2) {
         case "coowner" -> "co-owner";
         case "dev" -> "developer";
         case "mod" -> "moderator";
         case "yt" -> "youtuber";
         default -> var2;
      };
      return hierarchy.contains(alias) ? alias : var2;
   }

   /** The configured display text for a rank ({@code ranks.display.<rank>}), with & codes and glyphs as written. */
   public String displayRaw(String rank) {
      String key = this.normalize(rank);
      String configured = this.plugin.getConfig().getString("ranks.display." + key);
      return configured != null ? configured : "&7&l[" + key.toUpperCase(Locale.ROOT) + "]";
   }

   public String display(String var1) {
      return CombinedPlugin.color(this.displayRaw(var1));
   }

   /** The display text as MiniMessage, for {@code "!rank"} message placeholders. */
   private String displayMini(String rank) {
      return Text.legacyToMini(this.displayRaw(rank));
   }

   public String getRank(UUID var1) {
      if (LuckPermsRanks.available()) {
         try {
            String fromLuckPerms = LuckPermsRanks.loadedRank(var1, this.hierarchy());
            if (fromLuckPerms != null) {
               return fromLuckPerms;
            }
         } catch (Throwable var4) {
            // LuckPerms not ready: fall back to the stored rank
         }
      }
      return this.normalize(this.data.getRank(var1));
   }

   static boolean lpcInstalled() {
      return Bukkit.getPluginManager().isPluginEnabled("LPC");
   }

   static boolean tabInstalled() {
      return Bukkit.getPluginManager().isPluginEnabled("TAB");
   }

   // ------------------------------------------------------------------ changing ranks

   /**
    * Why {@code editor} may not give {@code target} the rank {@code rank}, as a messages.yml key, or null if allowed.
    * Console and OPs may do anything, including OPs changing their own rank. Other staff need
    * adminpanel.ranks, can't change their own rank, and can only change players ranked below them, to ranks below
    * their own.
    */
   public String denyReason(CommandSender editor, UUID target, String targetCurrentRank, String rank) {
      if (!this.isEnabled()) {
         return "ranks.disabled";
      }
      if (!this.hierarchy().contains(this.normalize(rank))) {
         return "ranks.unknown-rank";
      }
      if (!(editor instanceof Player player)) {
         return null;
      }
      // OPs may give anyone any rank, themselves included
      if (player.isOp()) {
         return null;
      }
      if (player.getUniqueId().equals(target)) {
         return "ranks.self";
      }
      if (!player.hasPermission("adminpanel.ranks")) {
         return "no-permission";
      }
      int own = this.position(this.getRank(player.getUniqueId()));
      return own < this.position(targetCurrentRank) && own < this.position(rank) ? null : "ranks.too-high";
   }

   /**
    * Gives {@code target} the rank {@code rank}, checking {@code editor}'s rights against the target's rank as stored
    * right now. Works for offline players. {@code done} runs on the main thread afterwards with true on success.
    */
   public void assign(CommandSender editor, UUID target, String targetName, String rank, Consumer<Boolean> done) {
      String wanted = this.normalize(rank);
      if (!this.saving.add(target)) {
         Messages.send(editor, "ranks.busy", "player", targetName);
         done.accept(false);
         return;
      }
      Consumer<Boolean> finish = ok -> {
         this.saving.remove(target);
         done.accept(ok);
      };

      if (!LuckPermsRanks.available()) {
         String reason = this.denyReason(editor, target, this.getRank(target), wanted);
         if (reason != null) {
            Messages.send(editor, reason);
            finish.accept(false);
            return;
         }
         this.data.setRank(target, wanted);
         this.plugin.getLogger().info("LuckPerms isn't installed, so " + targetName + "'s rank (" + wanted + ") is only stored in AdminGUIPanel.");
         this.announce(editor, target, targetName, wanted);
         Messages.send(editor, "ranks.panel-only");
         finish.accept(true);
         return;
      }

      // read the target's current rank from LuckPerms (loads offline players), then check, then write
      List<String> hierarchy = this.hierarchy();
      LuckPermsRanks.loadRank(target, hierarchy).whenComplete((current, loadError) -> runSync(() -> {
         if (loadError != null) {
            this.plugin.getLogger().warning("LuckPerms couldn't load " + targetName + ": " + loadError);
            Messages.send(editor, "ranks.failed", "player", targetName, "error", String.valueOf(loadError.getMessage()));
            finish.accept(false);
            return;
         }
         String currentRank = current != null ? current : this.normalize(this.data.getRank(target));
         String reason = this.denyReason(editor, target, currentRank, wanted);
         if (reason != null) {
            Messages.send(editor, reason);
            finish.accept(false);
            return;
         }
         LuckPermsRanks.assign(target, this.change(wanted, hierarchy)).whenComplete((outcome, error) -> runSync(() -> {
            LuckPermsRanks.Result result = error == null && outcome != null
               ? outcome
               : new LuckPermsRanks.Result(LuckPermsRanks.Outcome.FAILED, String.valueOf(error));
            switch (result.outcome()) {
               case SAVED -> {
                  this.data.setRank(target, wanted);
                  this.announce(editor, target, targetName, wanted);
                  finish.accept(true);
               }
               case MISSING_GROUP -> {
                  Messages.send(editor, "ranks.missing-group", "group", wanted);
                  finish.accept(false);
               }
               default -> {
                  this.plugin.getLogger().warning("LuckPerms rank change for " + targetName + " failed: " + result.detail());
                  Messages.send(editor, "ranks.failed", "player", targetName, "error", String.valueOf(result.detail()));
                  finish.accept(false);
               }
            }
         }));
      }));
   }

   /** The LuckPerms edit for a rank: the group, plus its configured display as the player's prefix. */
   private LuckPermsRanks.Change change(String rank, List<String> hierarchy) {
      if (!this.plugin.getConfig().getBoolean("ranks.luckperms.set-prefix", true)) {
         return new LuckPermsRanks.Change(rank, hierarchy, null, 0, Set.of());
      }
      boolean space = this.plugin.getConfig().getBoolean("ranks.luckperms.prefix-trailing-space", true);
      Set<String> managed = new HashSet<>();
      for (String each : hierarchy) {
         String value = this.displayRaw(each);
         managed.add(value);
         managed.add(value + " ");
      }
      int base = this.plugin.getConfig().getInt("ranks.luckperms.prefix-priority", 10000);
      int priority = base + (hierarchy.size() - hierarchy.indexOf(rank));
      return new LuckPermsRanks.Change(rank, hierarchy, this.displayRaw(rank) + (space ? " " : ""), priority, managed);
   }

   private void announce(CommandSender editor, UUID target, String targetName, String rank) {
      Messages.send(editor, "ranks.changed", "player", targetName, "!rank", this.displayMini(rank));
      Player online = Bukkit.getPlayer(target);
      if (online != null) {
         if (online != editor) {
            Messages.send(online, "ranks.your-rank", "!rank", this.displayMini(rank));
         }
         this.refreshDisplay(online);
      }
   }

   /** Re-applies the name display now and a few times shortly after (LuckPerms/TAB/LPC update in the background). */
   private void refreshDisplay(Player player) {
      this.applyDisplay(player);
      JavaPlugin host = host();
      if (host != null) {
         for (long delay : new long[]{5L, 15L, 40L, 100L}) {
            Bukkit.getScheduler().runTaskLater(host, () -> this.applyDisplay(player), delay);
         }
      }
   }

   private static JavaPlugin host() {
      JavaPlugin host = ExtrasBootstrap.host();
      return host != null ? host : CombinedPlugin.hostPlugin();
   }

   static void runSync(Runnable task) {
      JavaPlugin host = host();
      if (Bukkit.isPrimaryThread() || host == null) {
         task.run();
      } else {
         Bukkit.getScheduler().runTask(host, task);
      }
   }

   // ------------------------------------------------------------------ name display

   /**
    * Name colour in the display name; rank in the tab list and above the head. The display name never carries the
    * rank, so chat plugins that add the LuckPerms prefix (LPC) don't show it twice. With TAB installed, TAB owns the
    * tab list and name tags, so those are left alone.
    */
   public void applyDisplay(Player var1) {
      if (var1 == null || !var1.isOnline()) {
         return;
      }
      String var3 = this.isEnabled() ? this.display(this.getRank(var1.getUniqueId())) : "";
      String var4 = "&f";
      try {
         if (this.plugin.nameColors() != null) {
            var4 = this.plugin.nameColors().getColor(var1);
         }
      } catch (Throwable var15) {
      }

      String name = CombinedPlugin.color(var4) + var1.getName() + CombinedPlugin.color("&r");
      try {
         var1.setDisplayName(name);
         var1.setCustomName(name);
         var1.setCustomNameVisible(false);
         if (!tabInstalled()) {
            var1.setPlayerListName(var3.isEmpty() ? name : var3 + " " + name);
         }
      } catch (Throwable var14) {
      }

      if (!tabInstalled()) {
         try {
            Scoreboard var7 = Bukkit.getScoreboardManager().getMainScoreboard();
            String var8 = ("cr" + var1.getUniqueId().toString().replace("-", "")).substring(0, 16);
            Team var9 = var7.getTeam(var8);
            if (var9 == null) {
               var9 = var7.registerNewTeam(var8);
            }

            String var10 = var3.isEmpty() ? "" : var3 + " ";
            if (var10.length() > 64) {
               var10 = var10.substring(0, 64);
            }

            var9.setPrefix(var10);
            var9.setOption(Option.NAME_TAG_VISIBILITY, OptionStatus.ALWAYS);

            for (Team var12 : var7.getTeams()) {
               if (var12 != var9 && var12.hasEntry(var1.getName())) {
                  var12.removeEntry(var1.getName());
               }
            }

            if (!var9.hasEntry(var1.getName())) {
               var9.addEntry(var1.getName());
            }

            var1.setScoreboard(var7);
         } catch (Throwable var16) {
         }
      }

      try {
         if (this.plugin.nameColors() != null) {
            this.plugin.nameColors().applyAll(var1);
         }
      } catch (Throwable var13) {
      }
   }
}
