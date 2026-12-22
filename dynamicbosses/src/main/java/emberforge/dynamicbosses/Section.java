package emberforge.dynamicbosses;

import org.bukkit.configuration.ConfigurationSection;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Reads values from the user's file and falls back to the bundled one.
 * A missing value silently uses the default; a bad one also prints a warning.
 */
final class Section {

    private final ConfigurationSection user; // null when missing
    private final ConfigurationSection def;
    private final String path;
    private final Consumer<String> warn;

    Section(ConfigurationSection user, ConfigurationSection def, String path, Consumer<String> warn) {
        this.user = user;
        this.def = def;
        this.path = path;
        this.warn = warn;
    }

    private Object raw(String key) {
        return user == null ? null : user.get(key);
    }

    void bad(String key, Object value, String expected) {
        String shown = value instanceof ConfigurationSection ? "a section" : "'" + value + "'";
        warn.accept(path + key + ": " + shown + " is not valid (" + expected + "). Using the default.");
    }

    void skipped(String key, Object value, String why) {
        warn.accept(path + key + ": '" + value + "' is skipped (" + why + ").");
    }

    Section sub(String key) {
        Object raw = raw(key);
        if (raw != null && !(raw instanceof ConfigurationSection)) bad(key, raw, "expected a section");
        ConfigurationSection d = def.getConfigurationSection(key);
        if (d == null) throw new IllegalStateException("Bundled config is missing " + path + key);
        return new Section(raw instanceof ConfigurationSection s ? s : null, d, path + key + ".", warn);
    }

    double num(String key, double min, double max) {
        Object raw = raw(key);
        if (raw != null) {
            Double value = null;
            if (raw instanceof Number n) value = n.doubleValue();
            else if (raw instanceof String s) {
                try {
                    value = Double.valueOf(s.trim());
                } catch (NumberFormatException ignored) {
                    // reported below
                }
            }
            if (value != null && value >= min && value <= max) return value;
            bad(key, raw, "expected a number from " + trim(min) + " to " + trim(max));
        }
        return def.getDouble(key);
    }

    int integer(String key, int min, int max) {
        return (int) Math.round(num(key, min, max));
    }

    boolean bool(String key) {
        Object raw = raw(key);
        if (raw instanceof Boolean b) return b;
        if (raw != null) bad(key, raw, "expected true or false");
        return def.getBoolean(key);
    }

    String text(String key) {
        Object raw = raw(key);
        if (raw instanceof String s && !s.isBlank()) return s;
        if (raw != null) bad(key, raw, "expected text");
        return def.getString(key, "");
    }

    /** A list as written. Falls back to the default when it isn't a list. */
    List<?> list(String key) {
        Object raw = raw(key);
        if (raw instanceof List<?> l) return l;
        if (raw != null) bad(key, raw, "expected a list");
        return defaultList(key);
    }

    List<?> defaultList(String key) {
        List<?> l = def.getList(key);
        return l == null ? List.of() : l;
    }

    List<Integer> ticks(String key) {
        List<Integer> out = new ArrayList<>();
        for (Object o : list(key)) {
            if (o instanceof Number n && n.intValue() >= 1 && n.intValue() <= 1200) out.add(n.intValue());
            else bad(key, o, "expected ticks from 1 to 1200");
        }
        if (out.isEmpty()) for (Object o : defaultList(key)) out.add(((Number) o).intValue());
        out.sort(null);
        return List.copyOf(out);
    }

    private static String trim(double d) {
        return d == Math.rint(d) ? String.valueOf((long) d) : String.valueOf(d);
    }
}
