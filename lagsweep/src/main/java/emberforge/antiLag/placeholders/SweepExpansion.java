package emberforge.antiLag.placeholders;

import emberforge.antiLag.AntiLag;
import emberforge.antiLag.manager.CleanupManager;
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
            case "status" -> "Running";
            case "next" -> String.valueOf(this.plugin.getSecondsUntilCleanup());
            default -> null;
        };
    }
}
