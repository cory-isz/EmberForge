package admingui.panel.rtp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import admingui.panel.TestServer;
import admingui.panel.extras.AsyncYamlSaver;
import admingui.panel.teams.TeamListener;
import admingui.panel.teams.TeamManager;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.concurrent.CompletableFuture;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.player.PlayerMoveEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;
import org.mockbukkit.mockbukkit.world.WorldMock;

class RtpServiceTest extends TestServer {
   private RtpService rtp;
   private WorldMock world;
   private PlayerMock player;

   @BeforeEach
   void setUp() throws Exception {
      Files.copy(Path.of("src/main/resources/rtp.yml"), this.plugin.getDataFolder().toPath().resolve("rtp.yml"), StandardCopyOption.REPLACE_EXISTING);
      // The test server doesn't load chunks asynchronously; this world hands the chunk back right away.
      this.world = new WorldMock(Material.GRASS_BLOCK, -64, 320, 70) {
         @Override
         public CompletableFuture<Chunk> getChunkAtAsync(int x, int z, boolean generate, boolean urgent) {
            return CompletableFuture.completedFuture(this.getChunkAt(x, z));
         }
      };
      this.world.setName("world");
      this.server.addWorld(this.world);
      this.rtp = new RtpService(this.plugin);
      this.rtp.start();
      this.server.getPluginManager().registerEvents(new RtpListener(this.rtp), this.plugin);
      this.player = this.server.addPlayer("Traveler");
      this.player.teleport(new Location(this.world, 0.5, this.world.getHighestBlockYAt(0, 0) + 1, 0.5));
      messages(this.player);
   }

   /** Runs ticks until the player has no teleport pending (or gives up). */
   private void settle() {
      for (int i = 0; i < 400 && this.rtp.countdownOf(this.player.getUniqueId()) != null; i++) {
         this.tick(1);
      }
      for (int i = 0; i < 50; i++) {
         this.tick(1);
      }
   }

   @Test
   void settingsLoad() {
      RtpSettings settings = this.rtp.settings();
      assertTrue(settings.destinations.containsKey("near"));
      assertTrue(settings.destinations.containsKey("nether"));
      assertFalse(settings.destinations.containsKey("end"), "no End destination shipped");
      assertEquals(180L, settings.cooldownFor(this.player));
      this.player.addAttachment(this.plugin, "adminpanel.rtp.cooldown.mvp", true);
      this.player.addAttachment(this.plugin, "adminpanel.rtp.cooldown.vip", true);
      assertEquals(30L, settings.cooldownFor(this.player), "lowest tier wins");
   }

   @Test
   void endIsRemovedOnceFromOldFiles() throws Exception {
      Path file = this.plugin.getDataFolder().toPath().resolve("rtp.yml");
      org.bukkit.configuration.file.YamlConfiguration old = org.bukkit.configuration.file.YamlConfiguration.loadConfiguration(file.toFile());
      old.set("updates", null);
      old.set("destinations.nether.slot", 21);
      old.set("destinations.end.world", "world_the_end");
      old.set("destinations.end.slot", 23);
      old.save(file.toFile());
      this.rtp.reload();
      assertFalse(this.rtp.settings().destinations.containsKey("end"), "shipped End destination removed");
      assertEquals(22, this.rtp.settings().destinations.get("nether").slot(), "Nether centred in the gap");

      // added back by the owner afterwards: stays
      old = org.bukkit.configuration.file.YamlConfiguration.loadConfiguration(file.toFile());
      old.set("destinations.end.world", "world_the_end");
      old.set("destinations.end.slot", 24);
      old.save(file.toFile());
      this.rtp.reload();
      assertTrue(this.rtp.settings().destinations.containsKey("end"), "only removed once");
   }

   @Test
   void columnsStayInTheRing() {
      RtpDestination near = this.rtp.destination("near");
      for (int i = 0; i < 500; i++) {
         int[] column = this.rtp.randomColumn(this.world, near);
         assertNotNull(column);
         double distance = Math.hypot(column[0], column[1]);
         assertTrue(distance >= near.minRadius() - 2 && distance <= near.maxRadius() + 2, "distance " + distance);
      }
   }

   @Test
   void everyDestinationFitsASmallBorder() {
      this.world.getWorldBorder().setCenter(0, 0);
      this.world.getWorldBorder().setSize(5250);
      int previousMax = 0;
      for (String id : java.util.List.of("near", "medium", "far")) {
         RtpDestination destination = this.rtp.destination(id);
         int[] ring = this.rtp.ring(this.world, destination);
         assertTrue(ring[1] <= 2625 - 16, id + " ends at " + ring[1]);
         assertTrue(ring[1] > previousMax, id + " should reach further than the one before");
         previousMax = ring[1];
         for (int i = 0; i < 300; i++) {
            int[] column = this.rtp.randomColumn(this.world, destination);
            assertNotNull(column, id + " found no spot inside the border");
            assertTrue(Math.abs(column[0]) < 2625 && Math.abs(column[1]) < 2625, id + " left the border");
         }
      }
      assertEquals(300, this.rtp.ring(this.world, this.rtp.destination("near"))[0], "short distances are left alone");
   }

   @Test
   void neverLandsFurtherThanTheSpawnLimit() {
      // spawn away from the border center, like a real server: the limit is measured from spawn
      this.world.setSpawnLocation(500, 70, -225);
      for (String id : java.util.List.of("near", "medium", "far", "desert")) {
         RtpDestination destination = this.rtp.destination(id);
         for (int i = 0; i < 300; i++) {
            int[] column = this.rtp.randomColumn(this.world, destination);
            assertNotNull(column, id + " found no spot");
            double fromSpawn = Math.hypot(column[0] - 500, column[1] + 225);
            assertTrue(fromSpawn <= 6500, id + " landed " + fromSpawn + " blocks from spawn");
         }
      }
      assertTrue(this.rtp.ring(this.world, this.rtp.destination("far"))[0] > this.rtp.ring(this.world, this.rtp.destination("medium"))[0],
         "far lands still start further out than wilderness");
   }

   @Test
   void teleportsAfterCountdownAndSetsCooldown() {
      Location before = this.player.getLocation();
      this.rtp.start(this.player, "near", false);
      this.settle();
      Location after = this.player.getLocation();
      assertNotEquals(before.getBlockX() + "," + before.getBlockZ(), after.getBlockX() + "," + after.getBlockZ(), () -> String.valueOf(messages(this.player)));
      double distance = Math.hypot(after.getX(), after.getZ());
      assertTrue(distance >= 300 - 2 && distance <= 2000 + 2, "landed " + distance + " blocks out");
      assertTrue(this.rtp.cooldownLeft(this.player) > 0L);

      // second try is blocked by the cooldown
      Location landed = this.player.getLocation();
      this.rtp.start(this.player, "near", false);
      this.settle();
      assertEquals(landed, this.player.getLocation());
   }

   @Test
   void movingCancelsCountdown() {
      this.rtp.start(this.player, "near", false);
      this.tick(1);
      assertNotNull(this.rtp.countdownOf(this.player.getUniqueId()));
      Location from = this.player.getLocation();
      Location to = from.clone().add(2, 0, 0);
      this.server.getPluginManager().callEvent(new PlayerMoveEvent(this.player, from, to));
      assertEquals(null, this.rtp.countdownOf(this.player.getUniqueId()));
      assertTrue(received(this.player, "cancelled"));
      assertEquals(0L, this.rtp.cooldownLeft(this.player), "no cooldown for a cancelled teleport");
   }

   @Test
   @SuppressWarnings({"deprecation", "removal"})
   void noDamageRightAfterLanding() {
      this.player.setOp(true); // skips the countdown
      this.player.addAttachment(this.plugin, "adminpanel.rtp.bypass.cooldown", false);
      this.rtp.start(this.player, "near", false);
      this.settle();
      EntityDamageEvent fall = new EntityDamageEvent(this.player, EntityDamageEvent.DamageCause.FALL, 10.0);
      this.server.getPluginManager().callEvent(fall);
      assertTrue(fall.isCancelled());
   }

   @Test
   void cooldownSurvivesRestart() {
      this.rtp.start(this.player, "near", false);
      this.settle();
      long left = this.rtp.cooldownLeft(this.player);
      assertTrue(left > 0L);
      this.rtp.shutdown();
      this.tick(1);
      AsyncYamlSaver.flushAll();
      RtpService restarted = new RtpService(this.plugin);
      restarted.start();
      assertTrue(restarted.cooldownLeft(this.player) > 0L);
   }

   @Test
   void unknownAndLockedDestinations() {
      this.rtp.start(this.player, "nowhere", false);
      assertTrue(received(this.player, "no RTP destination"));
      this.rtp.start(this.player, "nether", false);
      assertTrue(received(this.player, "isn't loaded"), "world_nether doesn't exist on the test server");
   }

   @Test
   void teamComesAlong() {
      TeamManager teams = new TeamManager(this.plugin);
      teams.load();
      this.server.getPluginManager().registerEvents(new TeamListener(teams), this.plugin);
      PlayerMock friend = this.server.addPlayer("Friend");
      friend.teleport(this.player.getLocation().clone().add(3, 0, 0));
      PlayerMock faraway = this.server.addPlayer("Faraway");
      faraway.teleport(this.player.getLocation().clone().add(500, 0, 0));
      teams.create(this.player, "Wolves", "WLF");
      teams.invite(this.player, friend);
      teams.accept(friend, null);
      teams.invite(this.player, faraway);
      teams.accept(faraway, null);
      Location farBefore = faraway.getLocation();

      this.rtp.start(this.player, "near", true);
      this.settle();
      assertEquals(this.player.getLocation().getBlockX(), friend.getLocation().getBlockX(), () -> String.valueOf(messages(this.player)));
      assertEquals(this.player.getLocation().getBlockZ(), friend.getLocation().getBlockZ());
      assertEquals(farBefore, faraway.getLocation(), "too far away to come along");
   }

   @Test
   void avoidsOtherTeamsHomes() {
      TeamManager teams = new TeamManager(this.plugin);
      teams.load();
      PlayerMock rival = this.server.addPlayer("Rival");
      rival.teleport(new Location(this.world, 1000, this.world.getHighestBlockYAt(1000, 0) + 1, 0));
      teams.create(rival, "Rivals", "RVL");
      teams.setHome(rival);
      ClaimCheck claims = new ClaimCheck(this.rtp.settings(), this.plugin.getLogger());
      assertTrue(claims.claimed(new Location(this.world, 1030, 70, 10), this.player.getUniqueId()));
      assertFalse(claims.claimed(new Location(this.world, 1200, 70, 10), this.player.getUniqueId()));
      assertFalse(claims.claimed(new Location(this.world, 1030, 70, 10), rival.getUniqueId()), "your own team's home is fine");
   }

   @Test
   void menuClickStartsTeleport() {
      RtpCommand.openMenu(this.player);
      int slot = this.rtp.destination("near").slot();
      this.player.simulateInventoryClick(this.player.getOpenInventory(), ClickType.LEFT, slot);
      this.tick(1);
      assertNotNull(this.rtp.countdownOf(this.player.getUniqueId()));
   }

   @Test
   void impossibleBiomeFailsWithoutCooldown() {
      // the test world is all plains, so "desert" can never be found
      this.rtp.start(this.player, "desert", false);
      this.settle();
      assertTrue(received(this.player, "Couldn't find a safe spot"));
      assertEquals(0L, this.rtp.cooldownLeft(this.player));
   }

   @Test
   void chargesCostOnceAndOnlyIfAffordable() throws Exception {
      admingui.panel.economy.EconomyStore economy = new admingui.panel.economy.EconomyStore(this.plugin);
      economy.start();
      admingui.panel.hooks.VaultHook.reset();
      java.nio.file.Path file = this.plugin.getDataFolder().toPath().resolve("rtp.yml");
      Files.writeString(file, Files.readString(file).replace("costs:\n  default: 0", "costs:\n  default: 250"));
      this.rtp.reload();

      Location start = this.player.getLocation();
      economy.set(this.player.getUniqueId(), 100.0);
      this.rtp.start(this.player, "near", false);
      this.settle();
      assertEquals(start, this.player.getLocation(), "can't afford it");
      assertTrue(received(this.player, "costs $250"));

      economy.set(this.player.getUniqueId(), 1000.0);
      this.rtp.start(this.player, "near", false);
      this.settle();
      assertNotEquals(start, this.player.getLocation());
      assertEquals(750.0, economy.balance(this.player.getUniqueId()), 0.001);
      economy.shutdown();
   }
}
