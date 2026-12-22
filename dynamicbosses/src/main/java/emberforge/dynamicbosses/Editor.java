package emberforge.dynamicbosses;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.function.Consumer;
import java.util.logging.Level;

/**
 * Changes the settings files for the menu. Every change starts from the file as it is on disk, is checked by the
 * same code that reads the settings, and is only saved when it causes no new problem.
 */
final class Editor {

    static final String CONFIG = "config.yml", BOSSES = "bosses.yml", MESSAGES = "messages.yml";

    private final DynamicBosses plugin;
    private final Set<String> backedUp = new HashSet<>();

    Editor(DynamicBosses plugin) {
        this.plugin = plugin;
    }

    /** @return null if the file can't be read */
    YamlConfiguration load(String file) {
        try {
            if (!Files.exists(path(file))) plugin.saveResource(file, false);
            return parse(Files.readString(path(file)));
        } catch (IOException | InvalidConfigurationException e) {
            return null;
        }
    }

    /** The default of a setting. A boss takes its defaults from the bundled boss of its type. */
    Object fallback(String file, YamlConfiguration user, String path) {
        YamlConfiguration bundled = plugin.bundled(file);
        if (!file.equals(BOSSES)) return bundled.get(path);
        int dot = path.indexOf('.');
        return dot < 0 ? null : bundled.get(type(user, path.substring(0, dot)) + path.substring(dot));
    }

    static String type(YamlConfiguration user, String id) {
        BossDef.Type t = BossDef.type(String.valueOf(user.get(id + ".type", id)));
        if (t == null) t = BossDef.type(id);
        return t == null ? "golem" : t.key();
    }

    /** @return what is wrong with the change, or null when it is saved and in use */
    String change(String file, String path, Consumer<YamlConfiguration> edit) {
        try {
            if (!Files.exists(path(file))) plugin.saveResource(file, false);
            String old = Files.readString(path(file));
            YamlConfiguration yml = parse(old);
            edit.accept(yml);
            String text = yml.saveToString();
            Set<String> known = plugin.problems(file, checkable(file, old));
            for (String problem : plugin.problems(file, checkable(file, text))) {
                if (!known.contains(problem)) return problem.replace(" Using the default.", "").replace(" It is skipped.", "");
            }
            write(file, old, text);
            plugin.apply(file, parse(text), touchesFight(file, path));
            return null;
        } catch (InvalidConfigurationException e) {
            return file + " has a mistake in it and can't be changed here. Fix the file first, /bosses reload shows where.";
        } catch (IllegalArgumentException | IllegalStateException e) {
            return e.getMessage();
        } catch (IOException e) {
            plugin.getLogger().log(Level.WARNING, "Could not save " + file, e);
            return file + " can't be saved, see the console.";
        }
    }

    private boolean touchesFight(String file, String path) {
        Boss live = plugin.manager().boss();
        if (live == null) return false;
        return switch (file) {
            case CONFIG -> path.equals("boss.extra-player-health");
            case BOSSES -> path.toLowerCase(Locale.ROOT).startsWith(live.def().id() + ".");
            default -> false;
        };
    }

    /** Disabled bosses aren't read, so they are switched on for the check. */
    private static YamlConfiguration checkable(String file, String text) throws InvalidConfigurationException {
        YamlConfiguration yml = parse(text);
        if (file.equals(BOSSES)) {
            for (String id : yml.getKeys(false)) {
                ConfigurationSection s = yml.getConfigurationSection(id);
                if (s != null && s.isBoolean("enabled")) s.set("enabled", true);
            }
        }
        return yml;
    }

    private static YamlConfiguration parse(String text) throws InvalidConfigurationException {
        YamlConfiguration yml = new YamlConfiguration();
        yml.options().width(100_000); // never folds a long text
        yml.loadFromString(text);
        return yml;
    }

    private Path path(String file) {
        return plugin.getDataFolder().toPath().resolve(file);
    }

    private void write(String file, String old, String text) throws IOException {
        if (backedUp.add(file)) Files.writeString(path(file + ".backup"), old); // as it was before the first change since the start
        Path tmp = path(file + ".tmp");
        Files.writeString(tmp, text);
        try {
            Files.move(tmp, path(file), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(tmp, path(file), StandardCopyOption.REPLACE_EXISTING);
        }
    }
}
