package emberforge.endReset;

import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.OfflinePlayer;
import org.bukkit.World;
import org.bukkit.entity.EnderDragon;

/** %endreset_locked%, %endreset_lock_time%, %endreset_lock_reason%, %endreset_dragon_alive%, %endreset_egg_holder%, %endreset_reserved% */
public class EndExpansion extends PlaceholderExpansion {
    private final EndReset plugin;

    public EndExpansion(EndReset plugin) {
        this.plugin = plugin;
    }

    @Override
    public String getIdentifier() {
        return "endreset";
    }

    @Override
    public String getAuthor() {
        return "Emberforge";
    }

    @Override
    public String getVersion() {
        return plugin.getPluginMeta().getVersion();
    }

    @Override
    public boolean persist() {
        return true;
    }

    @Override
    public String onRequest(OfflinePlayer player, String params) {
        return switch (params) {
            case "locked" -> String.valueOf(plugin.isEndLocked());
            case "lock_time" -> {
                long left = plugin.lockSecondsLeft();
                yield left > 0 ? EndReset.time(left) : "";
            }
            case "lock_reason" -> plugin.getLockReason();
            case "dragon_alive" -> {
                World end = plugin.getEndWorld();
                EnderDragon d = end == null || end.getEnderDragonBattle() == null ? null : end.getEnderDragonBattle().getEnderDragon();
                yield String.valueOf(d != null && !d.isDead());
            }
            case "egg_holder" -> plugin.getLastHolder();
            case "reserved" -> plugin.reservedName();
            default -> null;
        };
    }
}
