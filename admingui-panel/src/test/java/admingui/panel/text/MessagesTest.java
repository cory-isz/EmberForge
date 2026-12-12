package admingui.panel.text;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import admingui.panel.TestServer;
import admingui.panel.teams.TeamPermission;
import admingui.panel.teams.TeamRole;
import admingui.panel.teams.TeamUpgrade;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

class MessagesTest extends TestServer {
   private static final PlainTextComponentSerializer PLAIN = PlainTextComponentSerializer.plainText();

   @Test
   void legacyCodesStillWork() {
      LegacyComponentSerializer legacy = LegacyComponentSerializer.legacySection();
      assertEquals(legacy.serialize(LegacyComponentSerializer.legacyAmpersand().deserialize("&aHello &lWorld")), legacy.serialize(Text.parse("&aHello &lWorld")));
      assertEquals("Con » ok", PLAIN.serialize(Text.parse("<gradient:gold:red>Con</gradient> &7» &aok")));
   }

   @Test
   void playerTextCantInjectFormatting() {
      assertEquals("Hi <red>evil", PLAIN.serialize(Text.parse("Hi <player>", "player", "<red>evil")));
      assertEquals("Hi Steve", PLAIN.serialize(Text.parse("Hi <player>", "player", "Steve")));
   }

   /** Every key the code asks for must exist in messages.yml, or players would see "Missing message". */
   @Test
   void everyMessageKeyExists() throws IOException {
      YamlConfiguration messages = YamlConfiguration.loadConfiguration(new java.io.File("src/main/resources/messages.yml"));
      Set<String> keys = new TreeSet<>();
      Pattern call = Pattern.compile("Messages\\.(?:send|raw|rawList|get)\\([^\"]*?\"([a-z0-9.-]+)\"");
      Pattern literal = Pattern.compile("\"((?:teams|kits|rtp|homes|warps|gui|ranks|namecolor|prompt|admin|menu)\\.[a-z0-9.-]+)\"");
      try (Stream<Path> files = Files.walk(Path.of("src/main/java/admingui"))) {
         for (Path file : files.filter(path -> path.toString().endsWith(".java")).toList()) {
            String source = Files.readString(file);
            for (String line : source.split("\n")) {
               if (!line.contains("Messages") && !line.contains("button(") && !line.contains("ChatPrompt.ask")) {
                  continue; // config lookups like getConfig().getInt("rtp.cooldown-seconds") aren't messages
               }
               for (Pattern pattern : List.of(call, literal)) {
                  Matcher matcher = pattern.matcher(line);
                  while (matcher.find()) {
                     boolean configLookup = line.matches(".*\\.get(Boolean|Int|String|Long|Double|StringList)\\(\"" + Pattern.quote(matcher.group(1)) + "\".*");
                     if (matcher.group(1).contains(".") && !configLookup) {
                        keys.add(matcher.group(1));
                     }
                  }
               }
            }
         }
      }
      // keys built at runtime
      for (TeamRole role : TeamRole.values()) {
         keys.add("teams.roles." + role.key());
      }
      for (TeamPermission permission : TeamPermission.values()) {
         keys.add("teams.permissions." + permission.key() + ".name");
         keys.add("teams.permissions." + permission.key() + ".lore");
      }
      for (TeamUpgrade upgrade : TeamUpgrade.values()) {
         keys.add("teams.upgrades." + upgrade.key() + ".name");
         keys.add("teams.upgrades." + upgrade.key() + ".lore");
      }
      for (String kind : List.of("ally", "enemy", "request")) {
         keys.add("teams.menu.relation-" + kind);
      }
      for (String mode : List.of("public", "team", "ally")) {
         keys.add("teams.chat-modes." + mode);
      }
      for (admingui.panel.teams.TeamManager.Ranking ranking : admingui.panel.teams.TeamManager.Ranking.values()) {
         keys.add("teams.rankings." + ranking.name().toLowerCase());
      }

      YamlConfiguration config = YamlConfiguration.loadConfiguration(new java.io.File("src/main/resources/config.yml"));
      List<String> missing = new ArrayList<>();
      for (String key : keys) {
         if (key.endsWith(".") || key.endsWith("-") || config.contains(key) && !messages.contains(key) || key.equals("teams.yml")) {
            continue; // prefixes, config keys and file names caught by the pattern
         }
         if (!messages.contains(key)) {
            missing.add(key);
         }
      }
      assertTrue(missing.isEmpty(), "Missing from messages.yml: " + missing);

      // and every message must parse
      for (String key : messages.getKeys(true)) {
         if (messages.isString(key)) {
            Text.parse(messages.getString(key).replace("<prefix>", messages.getString("prefix")));
         } else if (messages.isList(key)) {
            messages.getStringList(key).forEach(Text::parse);
         }
      }
   }
}
