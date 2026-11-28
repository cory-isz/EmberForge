package admingui.panel.rewards;

import admingui.panel.hooks.VaultHook;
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
 * money: 250
 * items: [DIAMOND:2, BREAD:16]
 * commands: ["give &lt;player&gt; experience_bottle 8"]
 * team-xp: 50
 * </pre>
 */
public record Reward(double money, List<ItemStack> items, List<String> commands, long teamXp) {
   public static Reward parse(ConfigurationSection section, Logger logger, String where) {
      if (section == null) {
         return new Reward(0.0, List.of(), List.of(), 0L);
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
      return new Reward(Math.max(0.0, section.getDouble("money")), List.copyOf(items), List.copyOf(section.getStringList("commands")),
         Math.max(0L, section.getLong("team-xp")));
   }

   /** Hands everything over. Items that don't fit are dropped at the player's feet. */
   public void give(Player player) {
      if (this.money > 0.0) {
         VaultHook.deposit(player, this.money);
      }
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
      for (String command : this.commands) {
         Bukkit.dispatchCommand(Bukkit.getConsoleSender(), command.replace("<player>", player.getName()).replaceFirst("^/", ""));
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
      if (this.money > 0.0) {
         lines.add(Messages.raw("rewards.line-money").replace("<amount>", VaultHook.format(this.money)));
      }
      for (ItemStack item : this.items) {
         String name = item.getType().name().toLowerCase(Locale.ROOT).replace('_', ' ');
         lines.add(Messages.raw("rewards.line-item").replace("<amount>", String.valueOf(item.getAmount())).replace("<item>", name));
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
