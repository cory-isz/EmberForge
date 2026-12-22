package emberforge.dynamicbosses;

import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerResourcePackStatusEvent.Status;

import java.util.Set;
import java.util.UUID;

/** Remembers who turned the resource pack down, so they get the vanilla mob instead of broken textures. */
final class Packs {

    private final Set<UUID> declined = java.util.concurrent.ConcurrentHashMap.newKeySet();

    void update(Player player, Status status) {
        if (status == null) return;
        switch (status) {
            case DECLINED, FAILED_DOWNLOAD, INVALID_URL, FAILED_RELOAD, DISCARDED -> declined.add(player.getUniqueId());
            case SUCCESSFULLY_LOADED -> declined.remove(player.getUniqueId());
            default -> {
                // still in progress
            }
        }
    }

    void forget(Player player) {
        declined.remove(player.getUniqueId());
    }

    boolean declined(UUID player) {
        return declined.contains(player);
    }
}
