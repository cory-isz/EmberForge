package admingui.panel.gui;

import admingui.panel.text.Messages;
import java.io.File;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

/** Loads every {@code menus/*.yml} file and opens them by id (the file name without .yml). */
public final class MenuRegistry {
   private static final String[] BUNDLED = {"main.yml"};
   private static final Map<String, Definition> MENUS = new LinkedHashMap<>();
   private static final Set<String> REGISTERED_COMMANDS = new HashSet<>();

   public record Definition(String id, ConfigurationSection section) {
   }

   private MenuRegistry() {
   }

   public static void load(JavaPlugin plugin) {
      File folder = new File(plugin.getDataFolder(), "menus");
      if (!folder.isDirectory()) {
         folder.mkdirs();
         for (String name : BUNDLED) {
            plugin.saveResource("menus/" + name, false);
         }
      }

      MENUS.clear();
      File[] files = folder.listFiles((dir, name) -> name.toLowerCase(Locale.ROOT).endsWith(".yml"));
      if (files != null) {
         for (File file : files) {
            String id = file.getName().substring(0, file.getName().length() - 4).toLowerCase(Locale.ROOT);
            YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
            MENUS.put(id, new Definition(id, yaml));
            for (String label : yaml.getStringList("open-command")) {
               registerOpenCommand(plugin, label.toLowerCase(Locale.ROOT), id);
            }
         }
      }

      plugin.getLogger().info("Loaded " + MENUS.size() + " custom menu(s): " + String.join(", ", MENUS.keySet()));
   }

   public static List<String> ids() {
      return new ArrayList<>(MENUS.keySet());
   }

   /** Opens menu {@code id} for {@code player}, checking the menu's {@code permission} if it has one. */
   public static boolean open(Player player, String id) {
      Definition definition = MENUS.get(id.toLowerCase(Locale.ROOT));
      if (definition == null) {
         Messages.send(player, "menu.not-found", "menu", id);
         return false;
      }

      String permission = definition.section().getString("permission", "");
      if (!permission.isEmpty() && !player.hasPermission(permission)) {
         Messages.send(player, "no-permission");
         return false;
      }

      new ConfigMenu(player, definition).open();
      return true;
   }

   /** Lets a menu file add its own command, e.g. {@code open-command: [rules]} makes {@code /rules} open it. */
   private static void registerOpenCommand(JavaPlugin plugin, String label, String id) {
      if (label.isEmpty() || !REGISTERED_COMMANDS.add(label)) {
         return; // already registered (reload); it always looks the menu up by id, so it keeps working
      }

      Command command = new Command(label) {
         @Override
         public boolean execute(CommandSender sender, String alias, String[] args) {
            if (sender instanceof Player player) {
               MenuRegistry.open(player, id);
            } else {
               sender.sendMessage("Players only.");
            }
            return true;
         }
      };
      command.setDescription("Opens the " + id + " menu");
      if (!Bukkit.getCommandMap().register(plugin.getName().toLowerCase(Locale.ROOT), command)) {
         plugin.getLogger().warning("Menu " + id + ": /" + label + " is taken by another plugin; use /" + plugin.getName().toLowerCase(Locale.ROOT) + ":" + label);
      }
   }
}
