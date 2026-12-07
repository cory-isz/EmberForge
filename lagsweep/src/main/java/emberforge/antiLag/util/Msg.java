package emberforge.antiLag.util;

import emberforge.antiLag.AntiLag;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.command.CommandSender;

/** Color codes: &a style plus hex as &#rrggbb. */
public final class Msg {
    private static final LegacyComponentSerializer SERIALIZER = LegacyComponentSerializer.builder()
        .character('&').hexCharacter('#').hexColors().build();

    private Msg() {
    }

    public static Component color(String text) {
        return SERIALIZER.deserialize(text == null ? "" : text);
    }

    /** A message from config.yml (messages.key) with %placeholder% pairs filled in. */
    public static String raw(String key, Object... replacements) {
        String text = AntiLag.getInstance().getConfig().getString("messages." + key, "");
        for (int i = 0; i + 1 < replacements.length; i += 2) {
            text = text.replace("%" + replacements[i] + "%", String.valueOf(replacements[i + 1]));
        }
        return text;
    }

    public static Component get(String key, Object... replacements) {
        return color(raw(key, replacements));
    }

    public static Component prefixed(String key, Object... replacements) {
        return color(raw("prefix") + raw(key, replacements));
    }

    public static void send(CommandSender to, String text) {
        to.sendMessage(color(text));
    }

    /** 75 -> "1m 15s", 30 -> "30s" */
    public static String time(long seconds) {
        if (seconds < 60) {
            return seconds + "s";
        }
        long m = seconds / 60;
        long s = seconds % 60;
        return s == 0 ? m + "m" : m + "m " + s + "s";
    }

    /** 75 -> "01:15" */
    public static String clock(long seconds) {
        return String.format("%02d:%02d", Math.max(0, seconds) / 60, Math.max(0, seconds) % 60);
    }
}
