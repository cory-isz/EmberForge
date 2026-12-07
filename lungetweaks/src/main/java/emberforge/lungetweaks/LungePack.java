package emberforge.lungetweaks;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.stream.Stream;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

/**
 * Builds the Lunge data pack from config.yml. Minecraft changed the JSON syntax a few times,
 * so the pack has one copy per syntax (as overlays), all built from the same settings.
 */
final class LungePack {

    /** The four JSON dialects Lunge has been written in. */
    enum Syntax {
        V1_21_11(false, false, false), // "condition", unprefixed keys, no food check
        V26_1(false, false, true),     // "condition", unprefixed keys, type_specific {type: player}
        V26_2(false, true, true),      // "condition", minecraft: prefixed keys
        V26_3(true, true, true);       // "type", minecraft: prefixed keys

        final boolean typeKey;
        final boolean prefixed;
        final boolean food;

        Syntax(boolean typeKey, boolean prefixed, boolean food) {
            this.typeKey = typeKey;
            this.prefixed = prefixed;
            this.food = food;
        }
    }

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private LungePack() {
    }

    /** Loads config.yml from the data folder (creating it if missing) with the jar's defaults behind it. */
    static YamlConfiguration loadConfig(Path dataDir) throws IOException {
        Files.createDirectories(dataDir);
        Path file = dataDir.resolve("config.yml");
        if (!Files.exists(file)) {
            try (InputStream in = LungePack.class.getResourceAsStream("/config.yml")) {
                if (in != null) {
                    Files.copy(in, file);
                }
            }
        }
        YamlConfiguration config = YamlConfiguration.loadConfiguration(file.toFile());
        try (InputStream in = LungePack.class.getResourceAsStream("/config.yml")) {
            if (in != null) {
                config.setDefaults(YamlConfiguration.loadConfiguration(new InputStreamReader(in, StandardCharsets.UTF_8)));
            }
        }
        return config;
    }

    /** Deletes and rewrites the pack folder. */
    static void write(YamlConfiguration config, Path packDir) throws IOException {
        if (Files.exists(packDir)) {
            try (Stream<Path> walk = Files.walk(packDir)) {
                for (Path p : walk.sorted(Comparator.reverseOrder()).toList()) {
                    Files.delete(p);
                }
            }
        }
        ConfigurationSection lunge = config.getConfigurationSection("lunge");
        writeJson(packDir.resolve("pack.mcmeta"), mcmeta());
        writeJson(packDir.resolve("data/minecraft/enchantment/lunge.json"), enchantment(lunge, Syntax.V26_3));
        writeJson(packDir.resolve("o_1_21_11/data/minecraft/enchantment/lunge.json"), enchantment(lunge, Syntax.V1_21_11));
        writeJson(packDir.resolve("o_26_1/data/minecraft/enchantment/lunge.json"), enchantment(lunge, Syntax.V26_1));
        writeJson(packDir.resolve("o_26_2/data/minecraft/enchantment/lunge.json"), enchantment(lunge, Syntax.V26_2));
    }

    private static void writeJson(Path file, JsonObject json) throws IOException {
        Files.createDirectories(file.getParent());
        Files.writeString(file, GSON.toJson(json), StandardCharsets.UTF_8);
    }

    private static JsonObject mcmeta() {
        JsonObject pack = new JsonObject();
        pack.addProperty("description", "LungeTweaks: Lunge settings from config.yml");
        pack.add("min_format", nums(94, 1));
        pack.add("max_format", nums(121, 0));
        JsonArray entries = new JsonArray();
        entries.add(overlay("o_1_21_11", nums(94, 1), 100));
        entries.add(overlay("o_26_1", 101, 106));
        entries.add(overlay("o_26_2", 107, 120));
        JsonObject overlays = new JsonObject();
        overlays.add("entries", entries);
        JsonObject root = new JsonObject();
        root.add("pack", pack);
        root.add("overlays", overlays);
        return root;
    }

    private static JsonObject overlay(String dir, Object min, int max) {
        JsonObject o = new JsonObject();
        o.addProperty("directory", dir);
        if (min instanceof JsonArray a) {
            o.add("min_format", a);
        } else {
            o.addProperty("min_format", (Number) min);
        }
        o.addProperty("max_format", max);
        return o;
    }

    static JsonObject enchantment(ConfigurationSection c, Syntax s) {
        JsonObject root = new JsonObject();
        root.addProperty("anvil_cost", Math.max(1, c.getInt("enchanting.anvil-cost")));
        JsonObject description = new JsonObject();
        description.addProperty("translate", "enchantment.minecraft.lunge");
        root.add("description", description);

        // ---- what a lunge does ----
        JsonArray effects = new JsonArray();
        int durability = c.getInt("durability-cost");
        if (durability > 0) {
            JsonObject e = typed("minecraft:change_item_damage");
            e.addProperty("amount", (double) durability);
            effects.add(e);
        }
        double exhaust = c.getDouble("hunger.exhaustion");
        double exhaustLevel = c.getDouble("hunger.exhaustion-per-level");
        if (exhaust > 0 || exhaustLevel > 0) {
            JsonObject e = typed("minecraft:apply_exhaustion");
            e.add("amount", linear(exhaust, exhaustLevel));
            effects.add(e);
        }
        double push = c.getDouble("push.strength");
        double pushLevel = c.getDouble("push.strength-per-level");
        if (push != 0 || pushLevel != 0) {
            JsonObject e = typed("minecraft:apply_impulse");
            e.add("coordinate_scale", nums(1.0, c.getBoolean("push.follow-look-vertical") ? 1.0 : 0.0, 1.0));
            e.add("direction", nums(0.0, 0.0, 1.0));
            e.add("magnitude", linear(push, pushLevel));
            effects.add(e);
        }
        if (c.getBoolean("sound.enabled")) {
            JsonObject e = typed("minecraft:play_sound");
            e.addProperty("pitch", c.getDouble("sound.pitch"));
            JsonArray sounds = new JsonArray();
            sounds.add("minecraft:item.spear.lunge_1");
            sounds.add("minecraft:item.spear.lunge_2");
            sounds.add("minecraft:item.spear.lunge_3");
            e.add("sound", sounds);
            e.addProperty("volume", c.getDouble("sound.volume"));
            effects.add(e);
        }

        JsonObject effectRoot = new JsonObject();
        if (!effects.isEmpty()) {
            JsonObject allOf = typed("minecraft:all_of");
            allOf.add("effects", effects);
            JsonObject entry = new JsonObject();
            entry.add("effect", allOf);

            // ---- when a lunge is allowed ----
            JsonArray terms = new JsonArray();
            if (!c.getBoolean("allow-while-riding")) {
                JsonObject vehicle = new JsonObject();
                vehicle.add(key(s, "vehicle"), new JsonObject());
                JsonObject not = cond(s, "minecraft:inverted");
                not.add("term", entityProps(s, vehicle));
                terms.add(not);
            }
            if (!c.getBoolean("allow-while-gliding")) {
                terms.add(entityProps(s, flag(s, "is_fall_flying")));
            }
            if (!c.getBoolean("allow-in-water")) {
                terms.add(entityProps(s, flag(s, "is_in_water")));
            }
            int minFood = Math.min(20, c.getInt("hunger.min-food"));
            if (minFood > 0 && s.food) {
                JsonArray any = new JsonArray();
                JsonObject notPlayer = cond(s, "minecraft:inverted");
                notPlayer.add("term", entityProps(s, player(s, new JsonObject())));
                any.add(notPlayer);
                if (c.getBoolean("hunger.creative-ignores-food")) {
                    JsonObject gm = new JsonObject();
                    JsonArray modes = new JsonArray();
                    modes.add("creative");
                    gm.add("gamemode", modes);
                    any.add(entityProps(s, player(s, gm)));
                }
                JsonObject food = new JsonObject();
                JsonObject level = new JsonObject();
                JsonObject min = new JsonObject();
                min.addProperty("min", minFood);
                level.add("level", min);
                food.add("food", level);
                any.add(entityProps(s, player(s, food)));
                JsonObject anyOf = cond(s, "minecraft:any_of");
                anyOf.add("terms", any);
                terms.add(anyOf);
            }
            if (!terms.isEmpty()) {
                JsonObject req = cond(s, "minecraft:all_of");
                req.add("terms", terms);
                entry.add("requirements", req);
            }

            JsonArray list = new JsonArray();
            list.add(entry);
            effectRoot.add("minecraft:post_piercing_attack", list);
        }
        root.add("effects", effectRoot);

        JsonObject maxCost = new JsonObject();
        maxCost.addProperty("base", c.getInt("enchanting.max-cost"));
        maxCost.addProperty("per_level_above_first", c.getInt("enchanting.max-cost-per-level"));
        root.add("max_cost", maxCost);
        root.addProperty("max_level", Math.max(1, Math.min(255, c.getInt("max-level"))));
        JsonObject minCost = new JsonObject();
        minCost.addProperty("base", c.getInt("enchanting.min-cost"));
        minCost.addProperty("per_level_above_first", c.getInt("enchanting.min-cost-per-level"));
        root.add("min_cost", minCost);
        JsonArray slots = new JsonArray();
        slots.add("hand");
        root.add("slots", slots);
        root.addProperty("supported_items", c.getString("enchanting.supported-items"));
        root.addProperty("weight", Math.max(1, Math.min(1024, c.getInt("enchanting.weight"))));
        return root;
    }

    // ---------- JSON helpers ----------

    private static JsonObject typed(String type) {
        JsonObject o = new JsonObject();
        o.addProperty("type", type);
        return o;
    }

    private static JsonObject cond(Syntax s, String type) {
        JsonObject o = new JsonObject();
        o.addProperty(s.typeKey ? "type" : "condition", type);
        return o;
    }

    private static String key(Syntax s, String name) {
        return s.prefixed ? "minecraft:" + name : name;
    }

    private static JsonObject entityProps(Syntax s, JsonObject predicate) {
        JsonObject o = cond(s, "minecraft:entity_properties");
        o.addProperty("entity", "this");
        o.add("predicate", predicate);
        return o;
    }

    private static JsonObject flag(Syntax s, String flag) {
        JsonObject flags = new JsonObject();
        flags.addProperty(flag, false);
        JsonObject predicate = new JsonObject();
        predicate.add(key(s, "flags"), flags);
        return predicate;
    }

    private static JsonObject player(Syntax s, JsonObject fields) {
        JsonObject predicate = new JsonObject();
        if (s.prefixed) {
            predicate.add("minecraft:type_specific/player", fields);
        } else {
            JsonObject typeSpecific = new JsonObject();
            typeSpecific.addProperty("type", "minecraft:player");
            for (String k : fields.keySet()) {
                typeSpecific.add(k, fields.get(k));
            }
            predicate.add("type_specific", typeSpecific);
        }
        return predicate;
    }

    private static JsonObject linear(double base, double perLevel) {
        JsonObject o = typed("minecraft:linear");
        o.addProperty("base", base);
        o.addProperty("per_level_above_first", perLevel);
        return o;
    }

    private static JsonArray nums(Number... values) {
        JsonArray a = new JsonArray();
        for (Number v : values) {
            a.add(v);
        }
        return a;
    }
}
