package emberforge.ingamepanel;

import java.nio.charset.StandardCharsets;
import java.util.Locale;

/** Rules for names typed or uploaded by staff: one plain name, never a path. */
public final class FileNames {
    private FileNames() {}

    /** What's wrong with the name, or null if it's fine. */
    public static String problem(String name) {
        if (name == null || name.isBlank()) return "Type a name first.";
        if (name.equals(".") || name.equals("..")) return "That name can't be used.";
        if (!name.equals(name.strip()) || name.endsWith(".")) return "A name can't start or end with a space, or end with a dot.";
        if (name.getBytes(StandardCharsets.UTF_8).length > 200) return "That name is too long.";
        for (int k = 0; k < name.length(); k++) {
            char c = name.charAt(k);
            if (Character.isISOControl(c) || Character.isSurrogate(c) && !validPair(name, k) || "/\\:*?\"<>|".indexOf(c) >= 0)
                return "A name can't have / \\ : * ? \" < > | in it.";
        }
        return null;
    }

    private static boolean validPair(String s, int k) {
        return Character.isHighSurrogate(s.charAt(k))
                ? k + 1 < s.length() && Character.isLowSurrogate(s.charAt(k + 1))
                : k > 0 && Character.isHighSurrogate(s.charAt(k - 1));
    }

    public static boolean isJar(String name) {
        String n = name.toLowerCase(Locale.ROOT);
        return n.endsWith(".jar") || n.endsWith(".jar.disabled");
    }
}
