package emberforge.ingamepanel;

import java.io.IOException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.regex.Pattern;

/** Safe plugin jar file names. */
public final class JarNames {
    private JarNames() {}

    public static final Pattern PATTERN = Pattern.compile("[A-Za-z0-9._+\\- ()\\[\\]]{1,120}\\.jar(\\.disabled)?");

    /** Turns a download's name into a plain file name that stays in the plugins folder. */
    public static String safe(String raw) throws IOException {
        String name = URLDecoder.decode(raw.replace("+", "%2B"), StandardCharsets.UTF_8);
        name = name.substring(Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\')) + 1);
        name = name.replaceAll("[^A-Za-z0-9._+\\-]", "_");
        while (name.startsWith(".")) name = name.substring(1);
        if (name.isEmpty()) name = "plugin";
        if (!name.toLowerCase(Locale.ROOT).endsWith(".jar")) name = name + ".jar";
        if (name.length() > 120) name = name.substring(name.length() - 120);
        if (!PATTERN.matcher(name).matches()) throw new IOException("couldn't make a safe file name");
        return name;
    }
}
