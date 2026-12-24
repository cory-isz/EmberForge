package emberforge.skillranks;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

/** Reads and writes data.yml. */
final class Storage {
    private Storage() { }

    /** Throws if the file exists but can't be read, so that it is never overwritten with nothing. */
    static void load(File file, Ranks ranks) throws IOException, InvalidConfigurationException {
        if (!file.exists()) {
            return;
        }
        YamlConfiguration yml = new YamlConfiguration();
        yml.load(file);
        ConfigurationSection players = yml.getConfigurationSection("players");
        if (players == null) {
            if (file.length() == 0) {
                throw new InvalidConfigurationException("data.yml is empty");
            }
            return;
        }
        for (String key : players.getKeys(false)) {
            UUID id = uuid(key);
            ConfigurationSection p = players.getConfigurationSection(key);
            if (id == null || p == null) {
                throw new InvalidConfigurationException("bad player entry: " + key);
            }
            double points = Math.max(0, p.getDouble("points"));
            ranks.put(id, new PlayerStats(p.getString("name", "?"), points, p.getInt("kills"), p.getInt("deaths"),
                    p.getInt("other-deaths"), p.getLong("day"), p.getDouble("day-start", points)));
            ConfigurationSection recent = p.getConfigurationSection("recent-kills");
            if (recent != null) {
                Map<UUID, List<Long>> map = new HashMap<>();
                for (String victim : recent.getKeys(false)) {
                    UUID victimId = uuid(victim);
                    if (victimId != null) {
                        map.put(victimId, new ArrayList<>(recent.getLongList(victim)));
                    }
                }
                ranks.recentKills().put(id, map);
            }
        }
    }

    static String toText(Ranks ranks) {
        YamlConfiguration yml = new YamlConfiguration();
        yml.createSection("players");
        ranks.all().forEach((id, s) -> {
            ConfigurationSection p = yml.createSection("players." + id);
            p.set("name", s.name());
            p.set("points", s.points());
            p.set("kills", s.kills());
            p.set("deaths", s.deaths());
            p.set("other-deaths", s.otherDeaths());
            p.set("day", s.day());
            p.set("day-start", s.dayStart());
            Map<UUID, List<Long>> recent = ranks.recentKills().get(id);
            if (recent != null) {
                recent.forEach((victim, times) -> p.set("recent-kills." + victim, List.copyOf(times)));
            }
        });
        return yml.saveToString();
    }

    /** Writes to a second file first, so a crash mid-save can't damage the real one. */
    static void write(File file, String text) throws IOException {
        Path target = file.toPath();
        Files.createDirectories(target.getParent());
        Path temp = target.resolveSibling(file.getName() + ".tmp");
        Files.writeString(temp, text, StandardCharsets.UTF_8);
        try {
            Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private static UUID uuid(String text) {
        try {
            return UUID.fromString(text);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
