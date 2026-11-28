package admingui.panel.gui;

import admingui.panel.text.Text;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.sound.Sound;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/**
 * A menu built entirely from a file in {@code plugins/<plugin>/menus/}. See {@code menus/main.yml} for the format.
 *
 * Actions, run in order:
 * <ul>
 *   <li>{@code [player] <command>}: run a command as the player (no leading slash needed)</li>
 *   <li>{@code [console] <command>}: run a command from console. {@code <player>} is the clicker's name</li>
 *   <li>{@code [message] <text>}: send a message (MiniMessage or & codes)</li>
 *   <li>{@code [menu] <id>}: open another config menu</li>
 *   <li>{@code [sound] <sound> [volume] [pitch]}: play a sound, e.g. {@code [sound] ui.button.click}</li>
 *   <li>{@code [refresh]}: redraw this menu (updates placeholders)</li>
 *   <li>{@code [close]}: close the menu</li>
 * </ul>
 */
public final class ConfigMenu extends Menu {
   private final MenuRegistry.Definition definition;

   ConfigMenu(Player viewer, MenuRegistry.Definition definition) {
      super(viewer, definition.section().getInt("rows", 3), Text.parse(viewer, definition.section().getString("title", definition.id())));
      this.definition = definition;
   }

   @Override
   protected void render() {
      ConfigurationSection items = this.definition.section().getConfigurationSection("items");
      if (items != null) {
         for (String key : items.getKeys(false)) {
            ConfigurationSection item = items.getConfigurationSection(key);
            if (item == null) {
               continue;
            }

            String permission = item.getString("permission", "");
            if (!permission.isEmpty() && !this.viewer.hasPermission(permission)) {
               continue;
            }

            ItemStack icon = ItemBuilder.of(item.getString("material"), Material.STONE)
               .viewer(this.viewer)
               .name(item.getString("name", " "), "player", this.viewer.getName())
               .lore(item.getStringList("lore"), "player", this.viewer.getName())
               .amount(item.getInt("amount", 1))
               .glow(item.getBoolean("glow"))
               .modelData(item.getInt("model-data", 0))
               .skull("PLAYER_HEAD".equalsIgnoreCase(item.getString("material")) && item.getBoolean("own-head") ? this.viewer : null)
               .build();

            for (int slot : slots(item)) {
               this.set(slot, icon, click -> this.runActions(item, click));
            }
         }
      }

      String filler = this.definition.section().getString("filler", "GRAY_STAINED_GLASS_PANE");
      if (!filler.equalsIgnoreCase("none")) {
         this.fillEmpty(ItemBuilder.of(filler, Material.GRAY_STAINED_GLASS_PANE).name(" ").build());
      }
   }

   private static List<Integer> slots(ConfigurationSection item) {
      List<Integer> slots = new ArrayList<>(item.getIntegerList("slots"));
      if (item.contains("slot")) {
         slots.add(item.getInt("slot"));
      }
      return slots;
   }

   private void runActions(ConfigurationSection item, Click click) {
      List<String> actions = new ArrayList<>();
      if (click.shift() && item.contains("shift-actions")) {
         actions.addAll(item.getStringList("shift-actions"));
      } else if (click.right() && item.contains("right-actions")) {
         actions.addAll(item.getStringList("right-actions"));
      } else if (!click.right() && item.contains("left-actions")) {
         actions.addAll(item.getStringList("left-actions"));
      } else {
         actions.addAll(item.getStringList("actions"));
      }

      for (String action : actions) {
         this.run(action.trim());
      }
   }

   private void run(String action) {
      Player player = this.viewer;
      int split = action.indexOf(']');
      if (!action.startsWith("[") || split < 0) {
         MenuListener.plugin().getLogger().warning("Menu " + this.definition.id() + ": action needs a [type] prefix: " + action);
         return;
      }

      String type = action.substring(1, split).toLowerCase(Locale.ROOT);
      String value = action.substring(split + 1).trim().replace("<player>", player.getName());
      switch (type) {
         case "player" -> player.performCommand(stripSlash(Text.papi(player, value)));
         case "console" -> Bukkit.dispatchCommand(Bukkit.getConsoleSender(), stripSlash(Text.papi(player, value)));
         case "message" -> player.sendMessage(Text.parse(player, value));
         case "menu" -> MenuRegistry.open(player, value);
         case "refresh" -> this.refresh();
         case "close" -> this.close();
         case "sound" -> this.playSound(value);
         default -> MenuListener.plugin().getLogger().warning("Menu " + this.definition.id() + ": unknown action [" + type + "]");
      }
   }

   private void playSound(String value) {
      String[] parts = value.split("\\s+");
      try {
         float volume = parts.length > 1 ? Float.parseFloat(parts[1]) : 1.0F;
         float pitch = parts.length > 2 ? Float.parseFloat(parts[2]) : 1.0F;
         String name = parts[0];
         if (name.contains(".") || name.contains(":")) {
            this.viewer.playSound(Sound.sound(Key.key(name.toLowerCase(Locale.ROOT)), Sound.Source.MASTER, volume, pitch));
         } else {
            // Bukkit constant name, e.g. UI_BUTTON_CLICK
            org.bukkit.Sound sound = (org.bukkit.Sound)org.bukkit.Sound.class.getField(name.toUpperCase(Locale.ROOT)).get(null);
            this.viewer.playSound(this.viewer.getLocation(), sound, volume, pitch);
         }
      } catch (RuntimeException | ReflectiveOperationException e) {
         MenuListener.plugin().getLogger().warning("Menu " + this.definition.id() + ": bad sound '" + value + "'");
      }
   }

   private static String stripSlash(String command) {
      return command.startsWith("/") ? command.substring(1) : command;
   }
}
