package admingui.panel.rewards;

import admingui.panel.teams.Team;
import admingui.panel.teams.TeamManager;
import admingui.panel.text.Messages;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.logging.Logger;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/**
 * What a daily reward or quest gives. In YAML:
 * <pre>
 * items: [DIAMOND:2, BREAD:16]
 * commands: ["give &lt;player&gt; experience_bottle 8"]
 * keys: [mythic_crate:1]
 * team-xp: 50
 * </pre>
 * Keys are crate keys handed out by running {@code keyCommand} from the console once per entry.
 */
public record Reward(List<ItemStack> items, List<String> commands, List<Key> keys, String keyCommand, long teamXp) {
   /** CoreCrates 1.2.1: /corecrates keygive &lt;crate&gt; &lt;player&gt; [amount] (crate = file name in plugins/CoreCrates/crates). */
   public static final String DEFAULT_KEY_COMMAND = "corecrates keygive <crate> <player> <amount>";

   /** A number of keys for one crate. */
   public record Key(String crate, int amount) {
      /** "mythic_crate" -> "Mythic". */
      public String displayName() {
         String name = this.crate.replaceAll("(?i)_?crate$", "").replace('_', ' ').trim();
         if (name.isEmpty()) {
            name = this.crate;
         }
         return Character.toUpperCase(name.charAt(0)) + name.substring(1);
      }
   }

   public static Reward parse(ConfigurationSection section, Logger logger, String where) {
      return parse(section, logger, where, DEFAULT_KEY_COMMAND);
   }

   public static Reward parse(ConfigurationSection section, Logger logger, String where, String keyCommand) {
      String command = keyCommand == null || keyCommand.isBlank() ? DEFAULT_KEY_COMMAND : keyCommand;
      if (section == null) {
         return new Reward(List.of(), List.of(), List.of(), command, 0L);
      }
      List<ItemStack> items = new ArrayList<>();
      for (String entry : section.getStringList("items")) {
         String[] parts = entry.split(":");
         Material material = Material.matchMaterial(parts[0].trim());
         if (material == null || !material.isItem() || material.isAir()) {
            logger.warning(where + ": unknown item '" + entry + "'");
            continue;
         }
         int amount = 1;
         if (parts.length > 1) {
            try {
               amount = Math.max(1, Integer.parseInt(parts[1].trim()));
            } catch (NumberFormatException e) {
               logger.warning(where + ": bad amount in '" + entry + "'");
            }
         }
         items.add(new ItemStack(material, amount));
      }
      List<Key> keys = new ArrayList<>();
      for (String entry : section.getStringList("keys")) {
         String[] parts = entry.split(":");
         String crate = parts[0].trim();
         if (crate.isEmpty() || !crate.matches("[A-Za-z0-9_-]+")) {
            logger.warning(where + ": bad crate name in key '" + entry + "'");
            continue;
         }
         int amount = 1;
         if (parts.length > 1) {
            try {
               amount = Math.max(1, Integer.parseInt(parts[1].trim()));
            } catch (NumberFormatException e) {
               logger.warning(where + ": bad amount in key '" + entry + "'");
            }
         }
         keys.add(new Key(crate, amount));
      }
      return new Reward(List.copyOf(items), List.copyOf(section.getStringList("commands")), List.copyOf(keys), command,
         Math.max(0L, section.getLong("team-xp")));
   }

   /** The console commands this reward runs for {@code playerName}: the key commands first, then the custom ones. */
   public List<String> consoleCommands(String playerName) {
      List<String> lines = new ArrayList<>();
      for (Key key : this.keys) {
         lines.add(this.keyCommand.replace("<crate>", key.crate()).replace("<player>", playerName)
            .replace("<amount>", String.valueOf(key.amount())).replaceFirst("^/", ""));
      }
      for (String command : this.commands) {
         lines.add(command.replace("<player>", playerName).replaceFirst("^/", ""));
      }
      return lines;
   }

   /** Hands everything over. Items that don't fit are dropped at the player's feet. */
   public void give(Player player) {
      for (ItemStack item : this.items) {
         int left = item.getAmount();
         while (left > 0) {
            int stack = Math.min(left, item.getMaxStackSize());
            ItemStack copy = item.clone();
            copy.setAmount(stack);
            player.getInventory().addItem(copy).values().forEach(drop -> player.getWorld().dropItemNaturally(player.getLocation(), drop));
            left -= stack;
         }
      }
      for (String command : this.consoleCommands(player.getName())) {
         Bukkit.dispatchCommand(Bukkit.getConsoleSender(), command);
      }
      TeamManager teams = TeamManager.get();
      Team team = teams == null ? null : teams.teamOf(player.getUniqueId());
      if (this.teamXp > 0L && team != null) {
         teams.addXp(team, this.teamXp);
      }
   }

   /** One lore line per part of the reward, for menus. */
   public List<String> describe() {
      List<String> lines = new ArrayList<>();
      for (ItemStack item : this.items) {
         String name = item.getType().name().toLowerCase(Locale.ROOT).replace('_', ' ');
         lines.add(Messages.raw("rewards.line-item").replace("<amount>", String.valueOf(item.getAmount())).replace("<item>", name));
      }
      for (Key key : this.keys) {
         lines.add(Messages.raw("rewards.line-key").replace("<amount>", String.valueOf(key.amount())).replace("<crate>", key.displayName()));
      }
      if (this.teamXp > 0L) {
         lines.add(Messages.raw("rewards.line-team-xp").replace("<amount>", String.valueOf(this.teamXp)));
      }
      if (!this.commands.isEmpty()) {
         lines.add(Messages.raw("rewards.line-bonus"));
      }
      return lines;
   }

   /** The first item's material, for a menu icon, or {@code fallback}. */
   public Material iconOr(Material fallback) {
      return this.items.isEmpty() ? fallback : this.items.get(0).getType();
   }
}
