package emberforge.dynamicbosses;

import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/** The texts in messages.yml. An empty one is turned off. */
final class Messages {

    private static final Set<String> PER_BOSS = Set.of("spawn", "defeated", "left");

    private final Map<String, String> texts = new HashMap<>();

    Messages(YamlConfiguration user, YamlConfiguration def, Consumer<String> warn) {
        for (String key : def.getKeys(true)) {
            if (!(def.get(key) instanceof String fallback)) continue;
            String text = read(user, key, warn);
            texts.put(key, text == null ? fallback : text);
        }
        ConfigurationSection bosses = user.getConfigurationSection("per-boss");
        if (bosses == null) return;
        for (String key : bosses.getKeys(true)) {
            if (bosses.isConfigurationSection(key)) continue;
            String path = "per-boss." + key;
            if (!PER_BOSS.contains(key.substring(key.lastIndexOf('.') + 1))) {
                warn.accept("messages.yml " + path + ": only spawn, defeated and left can differ per boss. It is skipped.");
                continue;
            }
            String text = read(user, path, warn);
            if (text != null) texts.put(path.toLowerCase(java.util.Locale.ROOT), text);
        }
    }

    /** @return null when missing or unusable */
    private static String read(YamlConfiguration user, String key, Consumer<String> warn) {
        Object raw = user.get(key);
        if (raw == null) return null;
        if (raw instanceof String || raw instanceof Number || raw instanceof Boolean) {
            String text = String.valueOf(raw);
            try {
                MiniMessage.miniMessage().deserialize(text);
                return text;
            } catch (RuntimeException e) {
                warn.accept("messages.yml " + key + ": '" + text + "' is not valid, use <red> instead of colour codes. Using the default.");
                return null;
            }
        }
        warn.accept("messages.yml " + key + ": expected a text in quotes. Using the default.");
        return null;
    }

    static TagResolver with(String name, Object value) {
        return value instanceof Component c ? Placeholder.component(name, c) : Placeholder.unparsed(name, String.valueOf(value));
    }

    /** Empty when turned off. */
    Component get(String key, TagResolver... values) {
        String text = texts.getOrDefault(key, "");
        return text.isEmpty() ? Component.empty() : MiniMessage.miniMessage().deserialize(text, values);
    }

    boolean off(String key) {
        return texts.getOrDefault(key, "").isEmpty();
    }

    void send(Audience to, String key, TagResolver... values) {
        if (!off(key)) to.sendMessage(get(key, values));
    }

    /** The boss's own version of a message if it has one. */
    String key(String key, BossDef boss) {
        String own = "per-boss." + boss.id() + "." + key;
        return texts.containsKey(own) ? own : key;
    }

    void broadcast(String key, TagResolver... values) {
        if (!off(key)) Bukkit.broadcast(get(key, values));
    }
}
