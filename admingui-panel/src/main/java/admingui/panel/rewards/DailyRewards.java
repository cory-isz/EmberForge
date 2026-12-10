package admingui.panel.rewards;

import admingui.panel.gui.Gui;
import admingui.panel.gui.ItemBuilder;
import admingui.panel.gui.Menu;
import admingui.panel.text.Messages;
import admingui.panel.text.Text;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeMap;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.plugin.java.JavaPlugin;

/** /daily: one reward per day, streaks for coming back on consecutive days. */
public final class DailyRewards implements Listener {
   private final JavaPlugin plugin;
   private final ProgressStore store;
   private ResetClock clock;
   private final List<Day> days = new ArrayList<>();
   private boolean loop;
   private int graceDays;
   private boolean joinReminder;
   private String title;

   record Day(int number, Material icon, Reward reward) {
   }

   public DailyRewards(JavaPlugin plugin, ProgressStore store) {
      this.plugin = plugin;
      this.store = store;
   }

   public void reload() {
      File file = new File(this.plugin.getDataFolder(), "daily.yml");
      if (!file.exists()) {
         this.plugin.saveResource("daily.yml", false);
      }
      YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
      this.clock = new ResetClock(yaml.getString("timezone", "server"), yaml.getInt("reset-hour", 0));
      this.loop = !"repeat-last".equalsIgnoreCase(yaml.getString("after-last-day", "loop"));
      this.graceDays = Math.max(0, yaml.getInt("grace-days", 0));
      this.joinReminder = yaml.getBoolean("join-reminder", true);
      this.title = yaml.getString("menu.title", "<dark_gray>Daily Rewards");
      this.days.clear();
      ConfigurationSection section = yaml.getConfigurationSection("days");
      TreeMap<Integer, ConfigurationSection> sorted = new TreeMap<>();
      if (section != null) {
         for (String key : section.getKeys(false)) {
            try {
               sorted.put(Integer.parseInt(key), section.getConfigurationSection(key));
            } catch (NumberFormatException e) {
               this.plugin.getLogger().warning("daily.yml: day '" + key + "' isn't a number");
            }
         }
      }
      int number = 1;
      for (ConfigurationSection day : sorted.values()) {
         Reward reward = Reward.parse(day, this.plugin.getLogger(), "daily.yml day " + number);
         Material icon = Material.matchMaterial(day.getString("icon", ""));
         this.days.add(new Day(number++, icon == null ? reward.iconOr(Material.CHEST) : icon, reward));
      }
   }

   public ResetClock clock() {
      return this.clock;
   }

   public boolean claimedToday(Player player) {
      return this.store.of(player.getUniqueId()).lastDailyDay == this.clock.dayNumber();
   }

   /** The streak the player will have after claiming today (or has, if already claimed). */
   public int streakIfClaimed(Player player) {
      ProgressStore.PlayerProgress progress = this.store.of(player.getUniqueId());
      long today = this.clock.dayNumber();
      if (progress.lastDailyDay == today) {
         return progress.streak;
      }
      boolean kept = progress.lastDailyDay != Long.MIN_VALUE && today - progress.lastDailyDay <= 1L + this.graceDays;
      return kept ? progress.streak + 1 : 1;
   }

   /** Which reward day (1-based) a streak lands on. */
   int dayFor(int streak) {
      if (this.days.isEmpty()) {
         return 0;
      }
      return this.loop ? (streak - 1) % this.days.size() + 1 : Math.min(streak, this.days.size());
   }

   public void claim(Player player) {
      if (this.days.isEmpty()) {
         Messages.send(player, "daily.none-configured");
         return;
      }
      if (this.claimedToday(player)) {
         Messages.send(player, "daily.already-claimed", "time", ResetClock.format(this.clock.untilNextDay()));
         return;
      }
      ProgressStore.PlayerProgress progress = this.store.of(player.getUniqueId());
      int streak = this.streakIfClaimed(player);
      boolean lostStreak = streak == 1 && progress.streak > 1;
      progress.streak = streak;
      progress.lastDailyDay = this.clock.dayNumber();
      progress.totalDailyClaims++;
      this.store.markDirty();

      Day day = this.days.get(this.dayFor(streak) - 1);
      day.reward().give(player);
      player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.8F, 1.2F);
      if (lostStreak) {
         Messages.send(player, "daily.streak-lost");
      }
      Messages.send(player, "daily.claimed", "day", String.valueOf(day.number()), "streak", String.valueOf(streak));
   }

   public void open(Player player) {
      new DailyMenu(player).open();
   }

   @EventHandler
   public void onJoin(PlayerJoinEvent event) {
      if (!this.joinReminder || !admingui.panel.essentials.Features.enabled(admingui.panel.essentials.Features.Module.DAILY)) {
         return;
      }
      Player player = event.getPlayer();
      Bukkit.getScheduler().runTaskLater(this.plugin, () -> {
         if (player.isOnline() && !this.days.isEmpty() && !this.claimedToday(player)) {
            Messages.send(player, "daily.reminder", "streak", String.valueOf(this.streakIfClaimed(player)));
         }
      }, 60L);
   }

   private final class DailyMenu extends Menu {
      DailyMenu(Player viewer) {
         super(viewer, Math.min(6, 2 + (DailyRewards.this.days.size() + 6) / 7), Text.parse(viewer, DailyRewards.this.title));
      }

      @Override
      protected void render() {
         boolean claimed = DailyRewards.this.claimedToday(this.viewer);
         int streak = DailyRewards.this.streakIfClaimed(this.viewer);
         int todayIndex = DailyRewards.this.dayFor(streak);
         // days already behind you in this cycle
         int doneUpTo = claimed ? todayIndex : todayIndex - 1;

         for (Day day : DailyRewards.this.days) {
            int slot = 10 + (day.number() - 1) % 7 + (day.number() - 1) / 7 * 9;
            if (slot >= this.size() - 9) {
               break;
            }
            ItemBuilder icon;
            if (day.number() <= doneUpTo) {
               icon = ItemBuilder.of(Material.LIME_STAINED_GLASS_PANE).name(Messages.raw("daily.menu.day-claimed"), "day", String.valueOf(day.number()));
            } else if (day.number() == todayIndex && !claimed) {
               icon = ItemBuilder.of(day.icon()).name(Messages.raw("daily.menu.day-today"), "day", String.valueOf(day.number())).glow(true);
            } else {
               icon = ItemBuilder.of(day.icon()).name(Messages.raw("daily.menu.day-locked"), "day", String.valueOf(day.number()));
            }
            icon.lore(day.reward().describe());
            if (day.number() == todayIndex && !claimed) {
               icon.lore("").lore(Messages.raw("daily.menu.click-claim"));
               this.set(slot, icon.build(), click -> {
                  DailyRewards.this.claim(this.viewer);
                  this.refresh();
               });
            } else {
               this.set(slot, icon.build());
            }
         }

         this.set(this.size() - 5, ItemBuilder.of(Material.CLOCK)
            .name(Messages.raw("daily.menu.info-name"))
            .lore(Messages.rawList("daily.menu.info-lore"),
               "streak", String.valueOf(claimed ? streak : Math.max(0, streak - 1)),
               "total", String.valueOf(DailyRewards.this.store.of(this.viewer.getUniqueId()).totalDailyClaims),
               "time", ResetClock.format(DailyRewards.this.clock.untilNextDay()),
               "!status", Messages.raw(claimed ? "daily.menu.status-claimed" : "daily.menu.status-ready"))
            .build());
         this.set(this.size() - 1, Gui.close(), click -> this.close());
         this.fillEmpty(Gui.filler());
      }
   }
}
