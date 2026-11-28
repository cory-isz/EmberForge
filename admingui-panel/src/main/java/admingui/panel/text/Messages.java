package admingui.panel.text;

import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import net.kyori.adventure.text.Component;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * Every player-facing message, loaded from {@code messages.yml}.
 *
 * The bundled file is the source of defaults: keys added in a new version are copied into the server's file on
 * startup without touching anything the owner already changed. {@code <prefix>} works in every message.
 */
public final class Messages {
   private static final String FILE_NAME = "messages.yml";
   private static JavaPlugin plugin;
   private static YamlConfiguration messages = new YamlConfiguration();
   private static YamlConfiguration defaults = new YamlConfiguration();

   private Messages() {
   }

   public static void load(JavaPlugin owner) {
      plugin = owner;
      File file = new File(owner.getDataFolder(), FILE_NAME);
      if (!file.exists()) {
         owner.saveResource(FILE_NAME, false);
      }

      defaults = new YamlConfiguration();
      try (InputStream stream = owner.getResource(FILE_NAME)) {
         if (stream != null) {
            defaults = YamlConfiguration.loadConfiguration(new InputStreamReader(stream, StandardCharsets.UTF_8));
         }
      } catch (Exception e) {
         owner.getLogger().warning("Could not read bundled messages.yml: " + e.getMessage());
      }

      messages = YamlConfiguration.loadConfiguration(file);
      boolean added = false;
      for (String key : defaults.getKeys(true)) {
         if (!defaults.isConfigurationSection(key) && !messages.contains(key)) {
            messages.set(key, defaults.get(key));
            added = true;
         }
      }

      if (added) {
         try {
            messages.save(file);
         } catch (Exception e) {
            owner.getLogger().warning("Could not add new keys to messages.yml: " + e.getMessage());
         }
      }
   }

   /** Raw text for {@code key}, with {@code <prefix>} expanded. */
   public static String raw(String key) {
      String value = messages.getString(key, defaults.getString(key));
      if (value == null) {
         return "<red>Missing message: " + key;
      }
      return value.replace("<prefix>", prefix());
   }

   public static List<String> rawList(String key) {
      List<String> value = messages.contains(key) ? messages.getStringList(key) : defaults.getStringList(key);
      String prefix = prefix();
      return value.stream().map(line -> line.replace("<prefix>", prefix)).toList();
   }

   private static String prefix() {
      return messages.getString("prefix", defaults.getString("prefix", ""));
   }

   public static Component get(String key, String... placeholders) {
      return Text.parse(raw(key), placeholders);
   }

   public static Component get(Player viewer, String key, String... placeholders) {
      return Text.parse(viewer, raw(key), placeholders);
   }

   /** Sends {@code key} to {@code to}. A message set to an empty string in messages.yml is not sent at all. */
   public static void send(CommandSender to, String key, String... placeholders) {
      if (to == null) {
         return;
      }
      String text = raw(key);
      if (text.isEmpty()) {
         return;
      }
      to.sendMessage(to instanceof Player player ? Text.parse(player, text, placeholders) : Text.parse(text, placeholders));
   }

   public static JavaPlugin plugin() {
      return plugin;
   }
}
