package emberforge.antiLag;

import emberforge.antiLag.commands.AntiLagCommand;
import emberforge.antiLag.manager.CleanupManager;
import emberforge.antiLag.placeholders.SweepExpansion;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

public class AntiLag extends JavaPlugin {
    public static AntiLag instance;
    private BukkitTask timerTask;
    private long secondsUntilCleanup;

    public void onEnable() {
        instance = this;
        this.saveDefaultConfig();
        AntiLagCommand command = new AntiLagCommand(this);
        this.getCommand("antilag").setExecutor(command);
        this.getCommand("antilag").setTabCompleter(command);
        if (this.getServer().getPluginManager().getPlugin("PlaceholderAPI") != null) {
            new SweepExpansion(this).register();
            this.getLogger().info("PlaceholderAPI hooked!");
        }

        this.startTimer();
        this.getLogger().info("LagSweep v" + this.getPluginMeta().getVersion() + " enabled!");
    }

    public void onDisable() {
        if (this.timerTask != null) {
            this.timerTask.cancel();
        }
    }

    public void startTimer() {
        if (this.timerTask != null) {
            this.timerTask.cancel();
        }

        long interval = Math.max(10L, this.getConfig().getLong("settings.cleanup-interval", 360L));
        this.secondsUntilCleanup = interval;
        this.timerTask = Bukkit.getScheduler().runTaskTimer(this, () -> {
            this.secondsUntilCleanup--;
            long warn = this.getConfig().getLong("settings.warning-before", 30L);
            if (warn > 0L && this.secondsUntilCleanup == warn) {
                this.broadcast(this.getConfig().getString("messages.warning", "").replace("%seconds%", String.valueOf(warn)));
            }

            if (this.secondsUntilCleanup <= 0L) {
                CleanupManager.cleanup();
                this.broadcast(this.getConfig().getString("messages.cleared", "").replace("%removed%", String.valueOf(CleanupManager.removed)));
                this.secondsUntilCleanup = interval;
            }
        }, 20L, 20L);
    }

    public long getSecondsUntilCleanup() {
        return this.secondsUntilCleanup;
    }

    private void broadcast(String message) {
        if (this.getConfig().getBoolean("settings.broadcast", true) && !message.isEmpty()) {
            Bukkit.broadcast(color(message));
        }
    }

    public static Component color(String message) {
        return LegacyComponentSerializer.legacyAmpersand().deserialize(message);
    }

    public static AntiLag getInstance() {
        return instance;
    }
}
