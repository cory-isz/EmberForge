package emberforge.dynamicbosses;

import io.papermc.paper.registry.RegistryAccess;
import io.papermc.paper.registry.RegistryKey;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.NamespacedKey;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.IronGolem;
import org.bukkit.entity.Mob;
import org.bukkit.entity.PigZombie;
import org.bukkit.entity.PolarBear;

import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/** One boss from bosses.yml. */
record BossDef(
    String id, Type type, Component name, double weight, String model, float modelScale, double mobScale,
    double health, double speed, Set<NamespacedKey> biomes, Fight fight, List<LootEntry> loot,
    BossBar.Color barColor, BossBar.Overlay barStyle
) {

    static final List<String> BAR_COLORS = names(BossBar.Color.values());
    static final List<String> BAR_STYLES = names(BossBar.Overlay.values());

    static List<String> names(Enum<?>[] values) {
        return Arrays.stream(values).map(v -> v.name().toLowerCase(Locale.ROOT)).toList();
    }

    enum Type {
        GOLEM(IronGolem.class), MINOTAUR(PigZombie.class), YETI(PolarBear.class);

        final Class<? extends Mob> mob;

        Type(Class<? extends Mob> mob) {
            this.mob = mob;
        }

        String key() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    static Map<String, BossDef> readAll(YamlConfiguration user, YamlConfiguration bundled, Consumer<String> warn) {
        Map<String, BossDef> out = new LinkedHashMap<>();
        for (String id : user.getKeys(false)) {
            ConfigurationSection s = user.getConfigurationSection(id);
            if (s == null) {
                warn.accept("bosses.yml " + id + ": expected a section. " + (bundled.contains(id) ? "Using the default." : "Skipped."));
                if (!bundled.contains(id)) continue;
            }
            Type type = type(s == null ? id : s.getString("type", id));
            if (type == null) type = type(id);
            if (type == null) {
                warn.accept("bosses.yml " + id + ".type: must be golem, minotaur or yeti. Skipped.");
                continue;
            }
            if (s != null && s.contains("type") && type(String.valueOf(s.get("type"))) == null) {
                warn.accept("bosses.yml " + id + ".type: '" + s.get("type") + "' must be golem, minotaur or yeti. Using " + type.key() + ".");
            }
            Section section = new Section(s, bundled.getConfigurationSection(type.key()), "bosses.yml " + id + ".", warn);
            if (section.bool("enabled")) out.put(id.toLowerCase(Locale.ROOT), read(id.toLowerCase(Locale.ROOT), type, section));
        }
        return out;
    }

    static Type type(String text) {
        for (Type t : Type.values()) if (t.key().equalsIgnoreCase(text)) return t;
        return null;
    }

    private static BossDef read(String id, Type type, Section s) {
        Component name;
        try {
            name = MiniMessage.miniMessage().deserialize(s.text("name"));
        } catch (RuntimeException e) {
            s.bad("name", s.text("name"), "not valid MiniMessage");
            name = Component.text(id);
        }
        Set<NamespacedKey> biomes = biomes(s, s.list("biomes"));
        if (biomes.isEmpty()) {
            s.bad("biomes", "[]", "needs at least one biome that exists");
            biomes = biomes(s, s.defaultList("biomes"));
        }
        return new BossDef(id, type, name, s.num("weight", 0, 1000), s.text("model"),
            (float) s.num("model-scale", 0.1, 10), s.num("mob-scale", 0.1, 10),
            s.num("health", 1, 1_000_000), s.num("speed", 0.01, 2), biomes, Fight.read(type, s), LootEntry.read(s),
            BossBar.Color.valueOf(s.choice("bar-color", BAR_COLORS).toUpperCase(Locale.ROOT)),
            BossBar.Overlay.valueOf(s.choice("bar-style", BAR_STYLES).toUpperCase(Locale.ROOT)));
    }

    private static Set<NamespacedKey> biomes(Section s, List<?> names) {
        Set<NamespacedKey> out = new HashSet<>();
        var registry = RegistryAccess.registryAccess().getRegistry(RegistryKey.BIOME);
        for (Object o : names) {
            NamespacedKey key = NamespacedKey.fromString(String.valueOf(o).toLowerCase(Locale.ROOT));
            if (key != null && registry.get(key) != null) out.add(key);
            else s.skipped("biomes", o, "no such biome on this server");
        }
        return out;
    }
}
