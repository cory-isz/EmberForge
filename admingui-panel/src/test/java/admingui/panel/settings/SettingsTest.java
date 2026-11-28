package admingui.panel.settings;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import admingui.panel.TestServer;
import admingui.panel.extras.AsyncYamlSaver;
import org.bukkit.Location;
import org.bukkit.WeatherType;
import org.bukkit.entity.Cow;
import org.bukkit.entity.Zombie;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.inventory.ClickType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

class SettingsTest extends TestServer {
   private PlayerSettings settings;
   private PlayerMock player;

   @BeforeEach
   void setUp() {
      this.settings = new PlayerSettings(this.plugin);
      this.settings.start();
      this.server.getPluginManager().registerEvents(new SettingsListener(this.settings, 64), this.plugin);
      this.player = this.server.addPlayer("Settler");
   }

   private void click(int slot, ClickType type) {
      this.player.simulateInventoryClick(this.player.getOpenInventory(), type, slot);
   }

   private boolean spawnCancelled(Class<? extends org.bukkit.entity.LivingEntity> type, double x, CreatureSpawnEvent.SpawnReason reason) {
      Location at = this.player.getLocation().clone().add(x, 0, 0);
      CreatureSpawnEvent event = new CreatureSpawnEvent(at.getWorld().spawn(at, type), reason);
      this.server.getPluginManager().callEvent(event);
      return event.isCancelled();
   }

   @Test
   void menuTogglesEverything() {
      new SettingsMenu(this.player, this.settings).open();
      assertInstanceOf(SettingsMenu.class, this.player.getOpenInventory().getTopInventory().getHolder());

      this.click(10, ClickType.LEFT);
      assertFalse(this.settings.mobSpawns(this.player.getUniqueId()));

      this.click(12, ClickType.LEFT);
      assertEquals(PlayerSettings.Weather.CLEAR, this.settings.weather(this.player.getUniqueId()));
      assertEquals(WeatherType.CLEAR, this.player.getPlayerWeather());
      this.click(12, ClickType.RIGHT);
      assertEquals(PlayerSettings.Weather.SERVER, this.settings.weather(this.player.getUniqueId()));
      assertNull(this.player.getPlayerWeather());

      this.click(13, ClickType.RIGHT);
      assertEquals(PlayerSettings.Time.NIGHT, this.settings.time(this.player.getUniqueId()), "right-click cycles backwards");

      this.click(16, ClickType.LEFT);
      assertFalse(PlayerSettings.joinsTeamRtp(this.player.getUniqueId()));
   }

   @Test
   void mobSpawnsStopNearPlayersWhoTurnedThemOff() {
      assertFalse(this.spawnCancelled(Zombie.class, 10, CreatureSpawnEvent.SpawnReason.NATURAL));
      this.settings.setMobSpawns(this.player, false);
      assertTrue(this.spawnCancelled(Zombie.class, 10, CreatureSpawnEvent.SpawnReason.NATURAL));
      assertFalse(this.spawnCancelled(Zombie.class, 200, CreatureSpawnEvent.SpawnReason.NATURAL), "far away is untouched");
      assertFalse(this.spawnCancelled(Zombie.class, 10, CreatureSpawnEvent.SpawnReason.SPAWNER), "spawners still work");
      assertFalse(this.spawnCancelled(Cow.class, 10, CreatureSpawnEvent.SpawnReason.NATURAL), "animals still spawn");
   }

   @Test
   void choicesSurviveARestart() {
      this.settings.setMobSpawns(this.player, false);
      this.settings.setWeather(this.player, PlayerSettings.Weather.RAIN);
      this.settings.setTime(this.player, PlayerSettings.Time.SUNSET);
      AsyncYamlSaver.flushAll();

      PlayerSettings reloaded = new PlayerSettings(this.plugin);
      reloaded.start();
      assertFalse(reloaded.mobSpawns(this.player.getUniqueId()));
      assertEquals(PlayerSettings.Weather.RAIN, reloaded.weather(this.player.getUniqueId()));
      assertEquals(PlayerSettings.Time.SUNSET, reloaded.time(this.player.getUniqueId()));
      assertTrue(reloaded.teamRtp(this.player.getUniqueId()));
   }
}
