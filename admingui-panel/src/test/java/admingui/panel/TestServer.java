package admingui.panel;

import admingui.panel.extras.AsyncYamlSaver;
import admingui.panel.gui.ChatPrompt;
import admingui.panel.gui.MenuListener;
import admingui.panel.text.Messages;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.entity.PlayerMock;
import org.mockbukkit.mockbukkit.plugin.PluginMock;

/** Base for tests: a simulated server and a plugin with the real config.yml and messages.yml. */
public abstract class TestServer {
   protected ServerMock server;
   protected PluginMock plugin;

   @BeforeEach
   void startServer() throws Exception {
      this.server = MockBukkit.mock();
      this.plugin = MockBukkit.createMockPlugin("AdminGUIPanelTest");
      File data = this.plugin.getDataFolder();
      data.mkdirs();
      for (String resource : new String[]{"messages.yml", "rtp.yml", "shop.yml", "daily.yml", "quests.yml"}) {
         Files.copy(Path.of("src/main/resources/" + resource), data.toPath().resolve(resource), StandardCopyOption.REPLACE_EXISTING);
      }
      this.plugin.getConfig().setDefaults(YamlConfiguration.loadConfiguration(new File("src/main/resources/config.yml")));
      admingui.panel.extras.ExtrasBootstrap.addMissingConfigSettings(this.plugin);
      this.plugin.getConfig().set("economy.starting-balance", 100); // tests are written against $100
      Messages.load(this.plugin);
      // permission defaults from the real plugin.yml (e.g. adminpanel.teams.create: true)
      YamlConfiguration pluginYml = new YamlConfiguration();
      pluginYml.options().pathSeparator('|'); // permission names contain dots
      pluginYml.load(new File("src/main/resources/plugin.yml"));
      org.bukkit.configuration.ConfigurationSection permissions = pluginYml.getConfigurationSection("permissions");
      if (permissions != null) {
         for (String name : permissions.getKeys(false)) {
            String value = permissions.getString(name + "|default", "op");
            this.server.getPluginManager().addPermission(new org.bukkit.permissions.Permission(name,
               org.bukkit.permissions.PermissionDefault.getByName(value)));
         }
      }
      MenuListener.register(this.plugin);
      ChatPrompt.register(this.plugin);
   }

   @AfterEach
   void stopServer() {
      try {
         AsyncYamlSaver.flushAll();
      } finally {
         MockBukkit.unmock();
      }
   }

   /** Runs scheduled tasks, e.g. the next-tick save. */
   protected void tick(int ticks) {
      this.server.getScheduler().performTicks(ticks);
   }

   /** Every chat message the player has received since the last call, as plain text. */
   protected static List<String> messages(PlayerMock player) {
      List<String> out = new ArrayList<>();
      Component next;
      while ((next = player.nextComponentMessage()) != null) {
         out.add(PlainTextComponentSerializer.plainText().serialize(next));
      }
      return out;
   }

   protected static boolean received(PlayerMock player, String fragment) {
      return messages(player).stream().anyMatch(line -> line.contains(fragment));
   }
}
