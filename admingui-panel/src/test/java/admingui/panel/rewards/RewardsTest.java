package admingui.panel.rewards;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import admingui.panel.TestServer;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;
import org.mockbukkit.mockbukkit.world.WorldMock;

class RewardsTest extends TestServer {
   private static final Instant MONDAY_NOON = Instant.parse("2026-11-02T12:00:00Z");
   private ProgressStore progress;
   private DailyRewards daily;
   private QuestService quests;
   private PlayerMock player;

   private void at(Instant instant) {
      ResetClock.useClock(Clock.fixed(instant, ZoneId.of("UTC")));
   }

   private void day(int offset) {
      this.at(MONDAY_NOON.plusSeconds(offset * 86400L));
   }

   @BeforeEach
   void setUp() {
      this.day(0);
      this.progress = new ProgressStore(this.plugin);
      this.progress.start();
      this.daily = new DailyRewards(this.plugin, this.progress);
      this.daily.reload();
      this.quests = new QuestService(this.plugin, this.progress);
      this.quests.reload();
      new QuestListener(this.quests).start(this.plugin);
      this.player = this.server.addPlayer("Player");
   }

   @AfterEach
   void tearDown() {
      ResetClock.useClock(Clock.systemDefaultZone());
   }

   private int count(Material material) {
      int total = 0;
      for (ItemStack item : this.player.getInventory().getContents()) {
         if (item != null && item.getType() == material) {
            total += item.getAmount();
         }
      }
      return total;
   }

   @Test
   void dailyOncePerDay() {
      this.daily.claim(this.player);
      assertEquals(16, this.count(Material.BREAD), "day 1 gives 16 bread");
      this.daily.claim(this.player);
      assertEquals(16, this.count(Material.BREAD), "second claim the same day does nothing");
   }

   @Test
   void streakGrowsAndResets() {
      this.daily.claim(this.player);
      this.day(1);
      this.daily.claim(this.player);
      assertEquals(2, this.daily.streakIfClaimed(this.player));
      assertEquals(8, this.count(Material.IRON_INGOT), "day 2 gives 8 iron");
      this.day(3); // skipped a day
      assertEquals(1, this.daily.streakIfClaimed(this.player));
      this.daily.claim(this.player);
      assertTrue(received(this.player, "streak started over"));
   }

   @Test
   void streakLoopsAfterLastDay() {
      for (int i = 0; i < 8; i++) {
         this.day(i);
         this.daily.claim(this.player);
      }
      assertEquals(8, this.daily.streakIfClaimed(this.player));
      assertEquals(1, this.daily.dayFor(8), "day 8 loops back to the day 1 reward");
   }

   @Test
   void dailyChangesAtResetHourNotMidnight() {
      this.at(Instant.parse("2026-11-02T23:30:00Z"));
      this.daily.claim(this.player);
      this.at(Instant.parse("2026-11-03T00:30:00Z"));
      assertFalse(this.daily.claimedToday(this.player), "new day at midnight UTC (reset-hour 0)");
   }

   @Test
   void questsAssignedPerPeriod() {
      List<Quest> today = this.quests.quests(this.player, QuestService.DAILY);
      assertEquals(3, today.size());
      assertEquals(3, this.quests.quests(this.player, QuestService.WEEKLY).size());
      assertEquals(today, this.quests.quests(this.player, QuestService.DAILY), "same quests all day");
      this.day(1);
      this.quests.quests(this.player, QuestService.DAILY); // new day, fresh set (may overlap by chance)
      assertEquals(0L, this.progress.of(this.player.getUniqueId()).quests.get(QuestService.DAILY).progress.size());
   }

   /** Forces the player's daily quests to a known set. */
   private void giveDaily(String... ids) {
      this.quests.quests(this.player, QuestService.DAILY);
      ProgressStore.QuestSet set = this.progress.of(this.player.getUniqueId()).quests.get(QuestService.DAILY);
      set.ids.clear();
      set.ids.addAll(List.of(ids));
   }

   @Test
   void miningProgressAndClaim() {
      this.giveDaily("stone-miner");
      Quest quest = this.quests.quests(this.player, QuestService.DAILY).get(0);
      WorldMock world = this.server.addSimpleWorld("mine");
      for (int i = 0; i < 256; i++) {
         Block block = world.getBlockAt(i, 10, 0);
         block.setType(Material.STONE);
         this.server.getPluginManager().callEvent(new BlockBreakEvent(block, this.player));
      }
      assertEquals(256L, this.quests.progressOf(this.player, QuestService.DAILY, quest));
      assertTrue(received(this.player, "Quest complete"));
      List<String> keyCommands = new java.util.ArrayList<>();
      this.server.getCommandMap().register("test", new org.bukkit.command.Command("corecrates") {
         @Override
         public boolean execute(org.bukkit.command.CommandSender sender, String label, String[] args) {
            keyCommands.add(String.join(" ", args));
            return true;
         }
      });
      this.quests.claim(this.player, QuestService.DAILY, "stone-miner");
      assertEquals(2, this.count(Material.IRON_BLOCK), "stone miner gives 2 iron blocks");
      assertEquals(List.of("keygive common_crate Player 1"), keyCommands, "and one common key, in CoreCrates' argument order");
      this.quests.claim(this.player, QuestService.DAILY, "stone-miner");
      assertEquals(2, this.count(Material.IRON_BLOCK), "only once");
      assertEquals(1, keyCommands.size(), "key only once");
   }

   @Test
   void placedBlocksDontCountAsMining() {
      this.giveDaily("stone-miner");
      Quest quest = this.quests.quests(this.player, QuestService.DAILY).get(0);
      WorldMock world = this.server.addSimpleWorld("mine");
      Block block = world.getBlockAt(0, 10, 0);
      block.setType(Material.STONE);
      this.server.getPluginManager().callEvent(new BlockPlaceEvent(block, block.getState(), world.getBlockAt(0, 9, 0),
         new ItemStack(Material.STONE), this.player, true, EquipmentSlot.HAND));
      this.server.getPluginManager().callEvent(new BlockBreakEvent(block, this.player));
      assertEquals(0L, this.quests.progressOf(this.player, QuestService.DAILY, quest));
   }

   @Test
   void cantClaimUnfinished() {
      this.giveDaily("stone-miner");
      this.quests.claim(this.player, QuestService.DAILY, "stone-miner");
      assertEquals(0, this.count(Material.IRON_BLOCK));
   }

   @Test
   void progressSurvivesRestart() {
      this.giveDaily("stone-miner");
      this.quests.progress(this.player, QuestType.BREAK, "stone", 40);
      this.daily.claim(this.player);
      this.progress.shutdown();
      this.tick(1);
      admingui.panel.extras.AsyncYamlSaver.flushAll();
      ProgressStore reloaded = new ProgressStore(this.plugin);
      reloaded.start();
      assertEquals(40L, reloaded.of(this.player.getUniqueId()).quests.get(QuestService.DAILY).progress.get("stone-miner"));
      assertEquals(1, reloaded.of(this.player.getUniqueId()).streak);
   }

   @Test
   void questRewardsGiveKeysAndNoMoney() {
      org.bukkit.configuration.file.YamlConfiguration yaml = org.bukkit.configuration.file.YamlConfiguration.loadConfiguration(
         new java.io.File("src/main/resources/quests.yml"));
      for (String kind : List.of(QuestService.DAILY, QuestService.WEEKLY)) {
         org.bukkit.configuration.ConfigurationSection pool = yaml.getConfigurationSection(kind + ".pool");
         for (String id : pool.getKeys(false)) {
            org.bukkit.configuration.ConfigurationSection rewards = pool.getConfigurationSection(id + ".rewards");
            Reward reward = Reward.parse(rewards, this.plugin.getLogger(), id);
            assertFalse(reward.keys().isEmpty(), id + " gives a crate key");
            assertFalse(reward.items().isEmpty(), id + " gives items");
            assertTrue(reward.items().stream().noneMatch(i -> i.getType().name().contains("NETHERITE")), id + " gives no netherite");
            assertTrue(rewards.getStringList("commands").stream().noneMatch(c -> c.matches("(?i).*(eco|money|pay|balance).*")),
               id + " gives no money");
            String crate = reward.keys().get(0).crate();
            assertTrue(kind.equals(QuestService.DAILY) ? crate.equals("common_crate") : !crate.equals("common_crate"),
               id + ": daily quests give common keys, weekly ones rarer keys");
         }
      }
   }

   @Test
   void keyLinesAndCommands() {
      org.bukkit.configuration.file.YamlConfiguration yaml = new org.bukkit.configuration.file.YamlConfiguration();
      yaml.set("keys", List.of("mythic_crate:2", "bad crate!", "bliss_crate"));
      Reward reward = Reward.parse(yaml, this.plugin.getLogger(), "test", "/cc keygive <crate> <player> <amount>");
      assertEquals(2, reward.keys().size(), "a bad crate name is skipped");
      assertEquals(List.of("cc keygive mythic_crate Steve 2", "cc keygive bliss_crate Steve 1"), reward.consoleCommands("Steve"));
      assertEquals("Mythic", reward.keys().get(0).displayName());
      assertTrue(reward.describe().get(0).contains("2x Mythic crate key"));
      Reward fallback = Reward.parse(yaml, this.plugin.getLogger(), "test", "");
      assertEquals("corecrates keygive mythic_crate Steve 2", fallback.consoleCommands("Steve").get(0));
   }

   @Test
   void menusRender() {
      this.daily.open(this.player);
      assertTrue(this.player.getOpenInventory().getTopInventory().getHolder() instanceof admingui.panel.gui.Menu);
      this.quests.open(this.player);
      assertTrue(this.player.getOpenInventory().getTopInventory().getHolder() instanceof admingui.panel.gui.Menu);
   }
}
