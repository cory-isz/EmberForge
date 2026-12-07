package emberforge.antiLag.placeholders;

import emberforge.antiLag.AntiLag;
import emberforge.antiLag.manager.CleanupManager;
import emberforge.antiLag.util.Msg;
import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.OfflinePlayer;

public class SweepExpansion extends PlaceholderExpansion {
    private final AntiLag plugin;

    public SweepExpansion(AntiLag plugin) {
        this.plugin = plugin;
    }

    public String getIdentifier() {
        return "lagsweep";
    }

    public String getAuthor() {
        return "Emberforge";
    }

    public String getVersion() {
        return this.plugin.getPluginMeta().getVersion();
    }

    public boolean persist() {
        return true;
    }

    public String onRequest(OfflinePlayer player, String params) {
        return switch (params) {
            case "removed" -> String.valueOf(CleanupManager.removed);
            case "status" -> this.plugin.isPaused() ? "Paused" : "Running";
            case "paused" -> String.valueOf(this.plugin.isPaused());
            case "next" -> String.valueOf(this.plugin.getSecondsUntilCleanup());
            case "next_formatted" -> Msg.time(this.plugin.getSecondsUntilCleanup());
            case "next_clock" -> Msg.clock(this.plugin.getSecondsUntilCleanup());
            case "interval" -> String.valueOf(this.plugin.getInterval());
            case "total_removed" -> String.valueOf(CleanupManager.totalRemoved);
            case "lost_items" -> String.valueOf(this.plugin.getLostItems().size());
            default -> null;
        };
    }
}
