package emberforge.antiLag;

import emberforge.antiLag.commands.AntiLagCommand;
import emberforge.antiLag.commands.LostItemsCommand;
import emberforge.antiLag.gui.LostItems;
import emberforge.antiLag.manager.CleanupManager;
import emberforge.antiLag.placeholders.SweepExpansion;
import emberforge.antiLag.util.Msg;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.sound.Sound;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

public class AntiLag extends JavaPlugin {
    public static AntiLag instance;

    private BukkitTask timerTask;
    private long secondsUntilCleanup;
    private long interval;
    private boolean paused;
    private LostItems lostItems;
    private BossBar bossBar;
    private final Set<UUID> hiddenBar = new HashSet<>();

    @Override
    public void onEnable() {
        instance = this;
        saveDefaultConfig();
        // 1.2.x kept these under "settings"; move them so the user's choice survives the update.
        for (String what : new String[]{"items", "arrows", "xp"}) {
            String old = "settings.remove-" + what;
            if (getConfig().isSet(old)) {
                if (!getConfig().isSet("remove." + what)) {
                    getConfig().set("remove." + what, getConfig().getBoolean(old));
                }
                getConfig().set(old, null);
            }
        }
        getConfig().options().copyDefaults(true);
        saveConfig(); // adds settings that are new in this version, keeps the user's values

        lostItems = new LostItems(this);
        getServer().getPluginManager().registerEvents(lostItems, this);

        AntiLagCommand command = new AntiLagCommand(this);
        getCommand("antilag").setExecutor(command);
        getCommand("antilag").setTabCompleter(command);
        getCommand("lostitems").setExecutor(new LostItemsCommand(this));

        if (getServer().getPluginManager().getPlugin("PlaceholderAPI") != null) {
            new SweepExpansion(this).register();
            getLogger().info("PlaceholderAPI hooked!");
        }

        paused = !getConfig().getBoolean("settings.auto-cleanup", true);
        startTimer();
        getLogger().info("LagSweep v" + getPluginMeta().getVersion() + " enabled!");
    }

    @Override
    public void onDisable() {
        if (timerTask != null) {
            timerTask.cancel();
        }
        hideBar();
    }

    // ---------- timer ----------

    public void startTimer() {
        if (timerTask != null) {
            timerTask.cancel();
        }
        interval = Math.max(10L, getConfig().getLong("settings.cleanup-interval", 360L));
        secondsUntilCleanup = interval;
        hideBar();
        timerTask = Bukkit.getScheduler().runTaskTimer(this, this::tick, 20L, 20L);
    }

    private void tick() {
        lostItems.tick();
        if (paused) {
            return;
        }
        secondsUntilCleanup--;
        if (secondsUntilCleanup <= 0) {
            hideBar();
            autoCleanup();
            secondsUntilCleanup = interval;
            return;
        }
        countdown(secondsUntilCleanup);
    }

    private List<Long> warnings() {
        List<Long> list = new ArrayList<>();
        if (getConfig().isList("countdown.warnings")) {
            for (Object o : getConfig().getList("countdown.warnings")) {
                try {
                    list.add(Long.parseLong(String.valueOf(o).trim()));
                } catch (NumberFormatException ignored) {
                }
            }
        } else {
            long warn = getConfig().getLong("settings.warning-before", 30L);
            if (warn > 0) {
                list.add(warn);
            }
        }
        return list;
    }

    private void countdown(long left) {
        List<Long> warnings = warnings();
        long first = warnings.stream().mapToLong(Long::longValue).max().orElse(0);

        if (getConfig().getBoolean("countdown.bossbar", true) && first > 0 && left <= first) {
            updateBar(left, first);
        }
        if (!warnings.contains(left)) {
            return;
        }
        String time = Msg.time(left);
        if (getConfig().getBoolean("countdown.chat", true) && getConfig().getBoolean("settings.broadcast", true)) {
            Bukkit.broadcast(Msg.prefixed("warning", "time", time, "seconds", left));
        }
        Component actionbar = getConfig().getBoolean("countdown.actionbar", true)
            ? Msg.get("actionbar", "time", time, "seconds", left) : null;
        boolean title = left <= getConfig().getInt("countdown.title-last-seconds", 3);
        String soundId = soundId(getConfig().getString("countdown.sound", ""));
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (actionbar != null) {
                p.sendActionBar(actionbar);
            }
            if (title) {
                p.showTitle(Title.title(Msg.get("title", "time", time, "seconds", left),
                    Msg.get("subtitle", "time", time, "seconds", left),
                    Title.Times.times(Duration.ZERO, Duration.ofMillis(1100), Duration.ofMillis(200))));
            }
            if (soundId != null) {
                p.playSound(Sound.sound(Key.key(soundId), Sound.Source.MASTER, 0.8f, left <= 3 ? 1.6f : 1.0f));
            }
        }
    }

    /** "block.note_block.pling" (Minecraft sound id). Old enum-style names like BLOCK_NOTE_BLOCK_PLING also work. */
    private String soundId(String name) {
        if (name == null || name.isBlank()) {
            return null;
        }
        String id = name.trim().toLowerCase(Locale.ROOT).replace("minecraft:", "");
        if (!id.contains(".")) {
            // enum style: first underscore after the category becomes a dot, e.g. block_note_block_pling
            id = id.replaceFirst("^(block|entity|item|ambient|music|ui|weather|event|enchant|particle|intentionally)_", "$1.");
            int i = id.lastIndexOf('_');
            if (i > 0 && id.indexOf('.') > 0 && id.indexOf('.') < i) {
                id = id.substring(0, i) + "." + id.substring(i + 1);
            }
        }
        return Key.parseable(id) ? id : null;
    }

    /** Runs a cleanup for the timer, respecting min-entities. */
    private void autoCleanup() {
        int min = getConfig().getInt("settings.min-entities", 0);
        if (min > 0) {
            int wouldRemove = CleanupManager.count();
            if (wouldRemove < min) {
                getLogger().info("Cleanup skipped: only " + wouldRemove + " entities (min-entities: " + min + ").");
                return;
            }
        }
        announce(doCleanup(), true);
    }

    /** Removes entities everywhere and hands the items to Lost & Found. */
    public CleanupManager.Result doCleanup() {
        CleanupManager.Result result = CleanupManager.cleanup();
        lostItems.add(result.items());
        if (result.total() > 0) {
            StringBuilder sb = new StringBuilder("Removed " + result.total() + " entities");
            for (Map.Entry<String, Integer> e : result.perWorld().entrySet()) {
                sb.append(" | ").append(e.getKey()).append(": ").append(e.getValue());
            }
            getLogger().info(sb.toString());
        }
        return result;
    }

    public void announce(CleanupManager.Result result, boolean everyone) {
        if (!everyone || !getConfig().getBoolean("settings.broadcast", true)) {
            return;
        }
        String text = Msg.raw("prefix") + Msg.raw("cleared", "removed", result.total());
        if (lostItems.enabled() && !result.items().isEmpty()) {
            text += Msg.raw("cleared-lost");
        }
        Bukkit.broadcast(Msg.color(text));
    }

    // ---------- boss bar ----------

    private void updateBar(long left, long from) {
        float progress = Math.max(0f, Math.min(1f, (float) left / from));
        Component name = Msg.get("bossbar", "time", Msg.time(left), "seconds", left);
        if (bossBar == null) {
            BossBar.Color color;
            try {
                color = BossBar.Color.valueOf(getConfig().getString("countdown.bossbar-color", "YELLOW").toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException e) {
                color = BossBar.Color.YELLOW;
            }
            bossBar = BossBar.bossBar(name, progress, color, BossBar.Overlay.PROGRESS);
        } else {
            bossBar.name(name);
            bossBar.progress(progress);
        }
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (hiddenBar.contains(p.getUniqueId())) {
                p.hideBossBar(bossBar);
            } else {
                p.showBossBar(bossBar);
            }
        }
    }

    private void hideBar() {
        if (bossBar != null) {
            for (Player p : Bukkit.getOnlinePlayers()) {
                p.hideBossBar(bossBar);
            }
            bossBar = null;
        }
    }

    /** Toggles the countdown boss bar for one player. Returns true if it is now hidden. */
    public boolean toggleBar(Player player) {
        if (hiddenBar.remove(player.getUniqueId())) {
            return false;
        }
        hiddenBar.add(player.getUniqueId());
        if (bossBar != null) {
            player.hideBossBar(bossBar);
        }
        return true;
    }

    // ---------- state ----------

    public long getSecondsUntilCleanup() {
        return secondsUntilCleanup;
    }

    public void setSecondsUntilCleanup(long seconds) {
        secondsUntilCleanup = Math.max(1, seconds);
        hideBar();
    }

    public long getInterval() {
        return interval;
    }

    public boolean isPaused() {
        return paused;
    }

    public void setPaused(boolean paused) {
        this.paused = paused;
        if (paused) {
            hideBar();
        }
    }

    public LostItems getLostItems() {
        return lostItems;
    }

    /** Kept for compatibility with older code. */
    public static Component color(String message) {
        return Msg.color(message);
    }

    public static AntiLag getInstance() {
        return instance;
    }
}
