package admingui.panel.essentials;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import admingui.panel.admin.Tools;
import admingui.panel.tpa.TpaMain;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

/** Homes, spawn, /back, vanish, feature switches, temp mutes and staff chat, with the whole plugin loaded. */
class EssentialsTest {
   private ServerMock server;
   private TpaMain plugin;
   private World world;
   private PlayerMock player;
   private PlayerMock admin;

   private final List<String> log = new ArrayList<>();
   private final java.util.logging.Handler logHandler = new java.util.logging.Handler() {
      @Override
      public void publish(java.util.logging.LogRecord record) {
         if (record.getLevel().intValue() >= java.util.logging.Level.WARNING.intValue()) {
            EssentialsTest.this.log.add(record.getMessage() + (record.getThrown() == null ? "" : " " + record.getThrown()));
         }
      }

      @Override
      public void flush() {
      }

      @Override
      public void close() {
      }
   };

   /** What the player got and what the plugin logged, for failure messages. */
   private String why(PlayerMock p) {
      return "messages=" + drain(p) + " log=" + this.log;
   }

   @BeforeEach
   void start() {
      java.util.logging.Logger.getLogger("").addHandler(this.logHandler);
      this.server = MockBukkit.mock();
      this.plugin = MockBukkit.load(TpaMain.class);
      this.plugin.getConfig().set("essentials.warmup-seconds", 0);
      this.world = this.server.addSimpleWorld("essentials_test");
      this.player = this.server.addPlayer("Steve");
      this.admin = this.server.addPlayer("Admin");
      this.admin.setOp(true);
      this.server.getScheduler().performTicks(60);
      drain(this.player);
      drain(this.admin);
   }

   @AfterEach
   void stop() {
      java.util.logging.Logger.getLogger("").removeHandler(this.logHandler);
      MockBukkit.unmock();
   }

   private static List<String> drain(PlayerMock p) {
      List<String> out = new ArrayList<>();
      Component next;
      while ((next = p.nextComponentMessage()) != null) {
         out.add(PlainTextComponentSerializer.plainText().serialize(next));
      }
      return out;
   }

   private Location at(double x, double y, double z) {
      return new Location(this.world, x, y, z);
   }

   private static boolean same(Location a, Location b) {
      return a.getWorld().equals(b.getWorld()) && a.distanceSquared(b) < 0.01;
   }

   @Test
   void homesSetTeleportLimitAndDelete() {
      HomeService homes = EssentialsModule.get().homes();
      this.player.teleport(this.at(10, 64, 10));
      this.player.performCommand("sethome");
      assertEquals(List.of("home"), homes.homes(this.player.getUniqueId()), () -> this.why(this.player));

      this.player.teleport(this.at(100, 70, 100));
      this.player.performCommand("home");
      assertTrue(same(this.at(10, 64, 10), this.player.getLocation()), "teleported home");

      this.player.performCommand("sethome mine");
      this.player.performCommand("sethome farm");
      drain(this.player);
      this.player.performCommand("sethome fourth");
      assertEquals(3, homes.homes(this.player.getUniqueId()).size(), "default limit is 3");
      assertTrue(String.join(" ", drain(this.player)).contains("only have 3"));

      this.player.performCommand("sethome bad name!");
      assertEquals(3, homes.homes(this.player.getUniqueId()).size(), "bad names are refused");

      this.player.performCommand("delhome farm");
      assertEquals(List.of("home", "mine"), homes.homes(this.player.getUniqueId()));
   }

   @Test
   void homesSurviveARestartOfTheData() {
      this.player.teleport(this.at(5, 64, 5));
      this.player.performCommand("sethome base");
      this.server.getScheduler().performTicks(2);
      admingui.panel.extras.AsyncYamlSaver.flushAll();
      EssentialsData reloaded = new EssentialsData(this.plugin);
      reloaded.load();
      assertTrue(reloaded.hasHome(this.player.getUniqueId(), "base"));
      assertTrue(same(this.at(5, 64, 5), reloaded.home(this.player.getUniqueId(), "base")));
   }

   @Test
   void spawnAndBack() {
      this.admin.teleport(this.at(50, 80, 50));
      this.admin.performCommand("setspawn");
      this.player.teleport(this.at(-20, 64, 30));
      this.player.performCommand("spawn");
      assertTrue(same(this.at(50, 80, 50), this.player.getLocation()), () -> "at spawn " + this.player.getLocation() + " " + this.why(this.player) + " admin=" + drain(this.admin));

      this.player.performCommand("back");
      assertTrue(same(this.at(-20, 64, 30), this.player.getLocation()), "back where they were");
   }

   @Test
   void spawnHasCooldownButStaffSkipIt() {
      this.admin.teleport(this.at(50, 80, 50));
      this.admin.performCommand("setspawn");
      this.player.teleport(this.at(-20, 64, 30));
      this.player.performCommand("spawn");
      assertTrue(same(this.at(50, 80, 50), this.player.getLocation()), "first /spawn works");

      this.player.teleport(this.at(-20, 64, 30));
      drain(this.player);
      this.player.performCommand("spawn");
      assertTrue(same(this.at(-20, 64, 30), this.player.getLocation()), "second /spawn is on cooldown");
      List<String> got = drain(this.player);
      assertTrue(String.join(" ", got).contains("again in"), () -> "cooldown message " + got);

      this.admin.teleport(this.at(-20, 64, 30));
      this.admin.performCommand("spawn");
      this.admin.teleport(this.at(-20, 64, 30));
      this.admin.performCommand("spawn");
      assertTrue(same(this.at(50, 80, 50), this.admin.getLocation()), "staff skip the cooldown");

      this.plugin.getConfig().set("spawn.cooldown-seconds", 0);
      PlayerMock other = this.server.addPlayer("Alex");
      other.teleport(this.at(-20, 64, 30));
      other.performCommand("spawn");
      other.teleport(this.at(-20, 64, 30));
      other.performCommand("spawn");
      assertTrue(same(this.at(50, 80, 50), other.getLocation()), "cooldown 0 turns it off");
   }

   @Test
   void vanishHidesFromPlayersButNotStaff() {
      PlayerMock otherAdmin = this.server.addPlayer("Mod");
      otherAdmin.setOp(true);
      this.admin.performCommand("vanish");
      assertFalse(this.player.canSee(this.admin), () -> "players can't see vanished staff " + " " + this.why(this.admin));
      assertTrue(otherAdmin.canSee(this.admin), "staff still see them");

      this.admin.performCommand("vanish");
      assertTrue(this.player.canSee(this.admin), "visible again");
   }

   @Test
   void turnedOffFeatureIsBlocked() {
      Features.set(Features.Module.HOMES, false);
      PlayerCommandPreprocessEvent event = new PlayerCommandPreprocessEvent(this.player, "/home");
      this.server.getPluginManager().callEvent(event);
      assertTrue(event.isCancelled());
      List<String> got = drain(this.player);
      assertTrue(String.join(" ", got).contains("turned off"), () -> got + " log=" + this.log);

      Features.set(Features.Module.HOMES, true);
      PlayerCommandPreprocessEvent again = new PlayerCommandPreprocessEvent(this.player, "/home");
      this.server.getPluginManager().callEvent(again);
      assertFalse(again.isCancelled());
   }

   @Test
   void tempmuteBlocksChatCommandsAndNeedsATime() {
      this.admin.performCommand("tempmute Steve");
      assertFalse(Tools.muted(this.player.getUniqueId()), "no time given: usage only");

      this.admin.performCommand("tempmute Steve 10m");
      assertTrue(Tools.muted(this.player.getUniqueId()));
      PlayerCommandPreprocessEvent msg = new PlayerCommandPreprocessEvent(this.player, "/msg Admin hi");
      this.server.getPluginManager().callEvent(msg);
      assertTrue(msg.isCancelled(), "muted players can't /msg");

      this.admin.performCommand("unmute Steve");
      assertFalse(Tools.muted(this.player.getUniqueId()));
   }

   @Test
   void exemptPlayersCantBeMuted() {
      PlayerMock otherAdmin = this.server.addPlayer("Mod");
      otherAdmin.setOp(true);
      this.admin.performCommand("tempmute Mod 10m");
      assertFalse(Tools.muted(otherAdmin.getUniqueId()));
   }

   @Test
   void staffChatOneMessage() {
      this.admin.performCommand("staffchat hello team");
      List<String> got = drain(this.admin);
      assertTrue(String.join(" ", got).contains("hello team"), () -> "staff see it " + got + " log=" + this.log);
      assertFalse(String.join(" ", drain(this.player)).contains("hello team"), "players don't");
   }

   @Test
   void durations() {
      assertEquals("1h 30m", Tools.describe(Duration.ofMinutes(90)));
      assertEquals("7d", Tools.describe(Duration.ofDays(7)));
      assertEquals("30s", Tools.describe(Duration.ofSeconds(30)));
   }
}
