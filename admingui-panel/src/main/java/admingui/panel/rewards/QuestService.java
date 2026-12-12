package admingui.panel.rewards;

import admingui.panel.gui.Gui;
import admingui.panel.gui.ItemBuilder;
import admingui.panel.gui.Menu;
import admingui.panel.text.Messages;
import admingui.panel.text.Text;
import java.io.File;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

/** Daily and weekly quests: hands them out, counts progress, and pays out on claim. Main thread only. */
public final class QuestService {
   public static final String DAILY = "daily";
   public static final String WEEKLY = "weekly";

   private final JavaPlugin plugin;
   private final ProgressStore store;
   private ResetClock clock;
   private boolean autoClaim;
   private boolean ignoreCreative;
   private String title;
   private final Map<String, Map<String, Quest>> pools = new LinkedHashMap<>();
   private final Map<String, Integer> counts = new LinkedHashMap<>();

   public QuestService(JavaPlugin plugin, ProgressStore store) {
      this.plugin = plugin;
      this.store = store;
   }

   public void reload() {
      File file = new File(this.plugin.getDataFolder(), "quests.yml");
      if (!file.exists()) {
         this.plugin.saveResource("quests.yml", false);
      }
      YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
      this.clock = new ResetClock(yaml.getString("timezone", "server"), yaml.getInt("reset-hour", 0));
      this.autoClaim = yaml.getBoolean("auto-claim", false);
      this.ignoreCreative = yaml.getBoolean("ignore-creative", true);
      this.title = yaml.getString("menu.title", "<dark_gray>Quests");
      String keyCommand = yaml.getString("key-command", Reward.DEFAULT_KEY_COMMAND);
      this.pools.clear();
      this.counts.clear();
      for (String kind : List.of(DAILY, WEEKLY)) {
         Map<String, Quest> pool = new LinkedHashMap<>();
         ConfigurationSection section = yaml.getConfigurationSection(kind + ".pool");
         if (section != null) {
            for (String id : section.getKeys(false)) {
               ConfigurationSection quest = section.getConfigurationSection(id);
               Quest parsed = quest == null ? null : Quest.parse(id, quest, this.plugin.getLogger(), keyCommand);
               if (parsed != null) {
                  pool.put(id, parsed);
               }
            }
         }
         this.pools.put(kind, pool);
         this.counts.put(kind, Math.max(0, yaml.getInt(kind + ".count", 3)));
      }
   }

   private String period(String kind) {
      return kind.equals(WEEKLY) ? this.clock.weekKey() : this.clock.dayKey();
   }

   public Duration untilReset(String kind) {
      return kind.equals(WEEKLY) ? this.clock.untilNextWeek() : this.clock.untilNextDay();
   }

   /** The player's quest set for this period, handing out fresh random quests if the period changed. */
   ProgressStore.QuestSet current(Player player, String kind) {
      ProgressStore.PlayerProgress progress = this.store.of(player.getUniqueId());
      ProgressStore.QuestSet set = progress.quests.get(kind);
      String period = this.period(kind);
      if (set == null || !period.equals(set.period)) {
         set = new ProgressStore.QuestSet();
         set.period = period;
         List<String> pool = new ArrayList<>(this.pools.get(kind).keySet());
         Collections.shuffle(pool);
         set.ids.addAll(pool.subList(0, Math.min(this.counts.get(kind), pool.size())));
         progress.quests.put(kind, set);
         this.store.markDirty();
      }
      return set;
   }

   /** The player's current quests of this kind that still exist in quests.yml. */
   public List<Quest> quests(Player player, String kind) {
      List<Quest> out = new ArrayList<>();
      for (String id : this.current(player, kind).ids) {
         Quest quest = this.pools.get(kind).get(id);
         if (quest != null) {
            out.add(quest);
         }
      }
      return out;
   }

   public long progressOf(Player player, String kind, Quest quest) {
      return Math.min(quest.amount(), this.current(player, kind).progress.getOrDefault(quest.id(), 0L));
   }

   public boolean claimed(Player player, String kind, Quest quest) {
      return this.current(player, kind).claimed.contains(quest.id());
   }

   /** Something happened that might count toward a quest. Called by {@link QuestListener}. */
   public void progress(Player player, QuestType type, String target, long amount) {
      if (amount <= 0L || this.ignoreCreative && player.getGameMode() == GameMode.CREATIVE) {
         return;
      }
      for (String kind : this.pools.keySet()) {
         ProgressStore.QuestSet set = this.current(player, kind);
         for (Quest quest : this.quests(player, kind)) {
            if (quest.type() != type || !quest.matches(target)) {
               continue;
            }
            long before = set.progress.getOrDefault(quest.id(), 0L);
            if (before >= quest.amount()) {
               continue;
            }
            long after = Math.min(quest.amount(), before + amount);
            set.progress.put(quest.id(), after);
            this.store.markDirty();
            if (after >= quest.amount()) {
               player.playSound(player.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.6F, 1.0F);
               if (this.autoClaim) {
                  this.claim(player, kind, quest.id());
               } else {
                  Messages.send(player, "quests.completed", "quest", quest.name());
               }
            }
         }
      }
   }

   public void claim(Player player, String kind, String questId) {
      ProgressStore.QuestSet set = this.current(player, kind);
      Quest quest = this.pools.get(kind).get(questId);
      if (quest == null || !set.ids.contains(questId)) {
         return;
      }
      if (set.claimed.contains(questId)) {
         Messages.send(player, "quests.already-claimed");
         return;
      }
      if (set.progress.getOrDefault(questId, 0L) < quest.amount()) {
         Messages.send(player, "quests.not-done");
         return;
      }
      set.claimed.add(questId);
      this.store.markDirty();
      quest.reward().give(player);
      player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.8F, 1.4F);
      Messages.send(player, "quests.claimed", "quest", quest.name());
   }

   /** Admin: wipe a player's quests so they get new ones right away. */
   public void reset(Player player) {
      this.store.of(player.getUniqueId()).quests.clear();
      this.store.markDirty();
   }

   public void open(Player player) {
      new QuestMenu(player).open();
   }

   private static String bar(long have, long need) {
      int filled = (int)Math.min(20L, have * 20L / Math.max(1L, need));
      return "<green>" + "|".repeat(filled) + "<dark_gray>" + "|".repeat(20 - filled);
   }

   private final class QuestMenu extends Menu {
      QuestMenu(Player viewer) {
         super(viewer, 5, Text.parse(viewer, QuestService.this.title));
      }

      @Override
      protected void render() {
         this.row(QuestService.DAILY, 0, Material.SUNFLOWER);
         this.row(QuestService.WEEKLY, 2, Material.NETHER_STAR);
         this.set(this.size() - 1, Gui.close(), click -> this.close());
         this.fillEmpty(Gui.filler());
      }

      /** Header in column 0 of {@code row}, quests centered on the row below. */
      private void row(String kind, int row, Material headerIcon) {
         this.set(row * 9, ItemBuilder.of(headerIcon)
            .name(Messages.raw("quests.menu." + kind + "-header"))
            .lore(Messages.raw("quests.menu.resets-in"), "time", ResetClock.format(QuestService.this.untilReset(kind)))
            .build());

         List<Quest> quests = QuestService.this.quests(this.viewer, kind);
         int start = (row + 1) * 9 + (9 - Math.min(7, quests.size())) / 2;
         for (int i = 0; i < Math.min(7, quests.size()); i++) {
            Quest quest = quests.get(i);
            long have = QuestService.this.progressOf(this.viewer, kind, quest);
            boolean done = have >= quest.amount();
            boolean claimed = QuestService.this.claimed(this.viewer, kind, quest);
            String amount = String.valueOf(quest.amount());

            ItemBuilder icon = ItemBuilder.of(claimed ? Material.LIME_STAINED_GLASS_PANE : quest.icon())
               .name(Messages.raw(claimed ? "quests.menu.name-claimed" : done ? "quests.menu.name-done" : "quests.menu.name"),
                  "quest", quest.name())
               .lore(Messages.raw("quests.menu.description"), "description", quest.description().replace("<amount>", amount))
               .lore("")
               .lore(Messages.raw("quests.menu.progress"), "have", String.valueOf(have), "need", amount)
               .lore(bar(have, quest.amount()))
               .lore("")
               .lore(Messages.raw("quests.menu.rewards"))
               .lore(quest.reward().describe())
               .lore("")
               .lore(Messages.raw(claimed ? "quests.menu.status-claimed" : done ? "quests.menu.status-claim" : "quests.menu.status-progress"))
               .glow(done && !claimed);
            this.set(start + i, icon.build(), click -> {
               if (done && !claimed) {
                  QuestService.this.claim(this.viewer, kind, quest.id());
                  this.refresh();
               }
            });
         }
      }
   }
}
