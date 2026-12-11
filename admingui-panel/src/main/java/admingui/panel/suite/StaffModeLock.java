package admingui.panel.suite;

import admingui.panel.text.Messages;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * Creative and advantage commands (give, enchant, gamemode creative, heal, fly, ...) only work while the player is in
 * staff mode ({@code /staffmode}), even for staff and ops. Console, command blocks and functions are not affected.
 * The lists live in config.yml under {@code staff-mode-only}.
 */
public final class StaffModeLock implements Listener {
   /** Typed commands, without the slash. Two words ("eco give") block only that sub-command. */
   static final List<String> DEFAULT_COMMANDS = List.of(
      // vanilla
      "give", "item", "enchant", "gamemode", "effect", "xp", "experience", "summon", "attribute", "loot",
      "setblock", "fill", "fillbiome", "clone", "place", "tp", "teleport",
      // this plugin and common short forms from other plugins
      "gm", "gmc", "gmsp", "heal", "feed", "fly", "god", "speed", "flyspeed", "repair", "repairitems", "fix",
      "hat", "echest", "enderchest", "ec", "craft", "workbench", "wb", "anvil", "top", "tppos", "tpw", "exp",
      "effects", "mobspawn", "i", "more", "egive",
      "eco give", "eco set", "economy give", "economy set", "crate give", "crate set");

   /** Panel buttons (tool names) that give an advantage. */
   static final List<String> DEFAULT_TOOLS = List.of(
      "god", "fly", "speed", "repair", "heal", "gamemode", "effects", "exp", "workbench", "enderchest", "mobspawn",
      "top", "tppos", "tpw");

   /** Game modes that give no advantage, so /gamemode survival still works outside staff mode. */
   private static final Set<String> FREE_MODES = Set.of("survival", "adventure", "s", "a", "0", "2");

   private static JavaPlugin plugin;

   private StaffModeLock() {
   }

   public static void register(JavaPlugin owner) {
      plugin = owner;
      Bukkit.getPluginManager().registerEvents(new StaffModeLock(), owner);
   }

   private static boolean enabled() {
      return plugin != null && plugin.isEnabled() && plugin.getConfig().getBoolean("staff-mode-only.enabled", true);
   }

   private static List<String> list(String key, List<String> fallback) {
      if (!plugin.getConfig().isList(key)) {
         return fallback;
      }
      return plugin.getConfig().getStringList(key).stream().map(entry -> entry.trim().toLowerCase(Locale.ROOT)).toList();
   }

   private static boolean inStaffMode(Player player) {
      StaffService staff = SuiteBootstrap.staff();
      return staff != null && staff.inStaffMode(player);
   }

   /** True (and tells the player) if the panel tool {@code tool} is locked for {@code sender} right now. */
   public static boolean blockTool(CommandSender sender, String tool) {
      if (!(sender instanceof Player player) || !enabled() || inStaffMode(player)) {
         return false;
      }
      if (!list("staff-mode-only.tools", DEFAULT_TOOLS).contains(tool.toLowerCase(Locale.ROOT))) {
         return false;
      }
      Messages.send(player, "staff-mode-only");
      return true;
   }

   /** True if the command line {@code line} (without the slash) is locked for {@code player} right now. */
   public static boolean blocksCommand(Player player, String line) {
      if (!enabled() || inStaffMode(player)) {
         return false;
      }
      return blocked(list("staff-mode-only.commands", DEFAULT_COMMANDS), line.trim().split("\\s+"), 0, 0);
   }

   private static boolean blocked(List<String> commands, String[] words, int start, int depth) {
      if (start >= words.length || depth > 8) {
         return false;
      }
      String name = words[start].toLowerCase(Locale.ROOT);
      int colon = name.indexOf(':');
      if (colon >= 0) {
         name = name.substring(colon + 1); // minecraft:give
      }
      if (name.equals("execute")) {
         // /execute ... run give @s diamond 64
         for (int i = start + 1; i < words.length; i++) {
            if (words[i].equalsIgnoreCase("run")) {
               return blocked(commands, words, i + 1, depth + 1);
            }
         }
         return false;
      }
      String next = start + 1 < words.length ? words[start + 1].toLowerCase(Locale.ROOT) : "";
      if (commands.contains(name + " " + next)) {
         return true;
      }
      if (!commands.contains(name)) {
         return false;
      }
      return !((name.equals("gamemode") || name.equals("gm")) && FREE_MODES.contains(next));
   }

   @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
   public void onCommand(PlayerCommandPreprocessEvent event) {
      String message = event.getMessage();
      if (message.length() > 1 && blocksCommand(event.getPlayer(), message.substring(1))) {
         event.setCancelled(true);
         Messages.send(event.getPlayer(), "staff-mode-only");
      }
   }
}
