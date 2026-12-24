package emberforge.ingamepanel;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Hides values like bot tokens and passwords before a file reaches the client,
 * and puts the real values back when the client saves the file.
 */
public final class Secrets {
    private Secrets() {}

    public static final String MASK = "\"***HIDDEN***\"";

    // key = value / key: value lines whose key mentions a token, password, secret, api key or webhook
    private static final Pattern LINE = Pattern.compile(
            "(?i)^(\\s*-?\\s*\"?[\\w.\\- ]*(?:token|password|passwd|secret|api[_-]?key|webhook)[\\w.\\- ]*\"?\\s*[:=]\\s*)(.*)$");

    /** True if the value part is worth hiding (not empty, not just empty quotes). */
    private static boolean hasValue(String value) {
        String v = value.trim();
        if (v.endsWith(",")) v = v.substring(0, v.length() - 1).trim();
        return !(v.isEmpty() || v.equals("\"\"") || v.equals("''") || v.equals("~") || v.equals("null")
                || v.equals("{") || v.equals("[") || v.equals("|") || v.equals(">"));
    }

    public static String mask(String text) {
        String[] lines = text.split("\n", -1);
        StringBuilder out = new StringBuilder(text.length());
        for (int n = 0; n < lines.length; n++) {
            if (n > 0) out.append('\n');
            String line = lines[n];
            String cr = line.endsWith("\r") ? "\r" : "";
            String body = cr.isEmpty() ? line : line.substring(0, line.length() - 1);
            Matcher m = LINE.matcher(body);
            if (m.matches() && hasValue(m.group(2))) {
                out.append(m.group(1)).append(MASK).append(cr);
            } else {
                out.append(line);
            }
        }
        return out.toString();
    }

    /**
     * Puts the original hidden values back into an edited file.
     * @return the restored text, or null if a hidden line can't be matched to an original value.
     */
    public static String restore(String edited, String original) {
        Map<String, Deque<String>> values = new HashMap<>();
        for (String line : original.split("\n", -1)) {
            String body = line.endsWith("\r") ? line.substring(0, line.length() - 1) : line;
            Matcher m = LINE.matcher(body);
            if (m.matches() && hasValue(m.group(2))) {
                values.computeIfAbsent(m.group(1).trim(), k -> new ArrayDeque<>()).add(m.group(2));
            }
        }
        String[] lines = edited.split("\n", -1);
        StringBuilder out = new StringBuilder(edited.length() + 64);
        for (int n = 0; n < lines.length; n++) {
            if (n > 0) out.append('\n');
            String line = lines[n];
            String cr = line.endsWith("\r") ? "\r" : "";
            String body = cr.isEmpty() ? line : line.substring(0, line.length() - 1);
            Matcher m = LINE.matcher(body);
            if (m.matches() && m.group(2).trim().equals(MASK)) {
                Deque<String> q = values.get(m.group(1).trim());
                if (q == null || q.isEmpty()) return null;
                out.append(m.group(1)).append(q.poll()).append(cr);
            } else {
                out.append(line);
            }
        }
        return out.toString();
    }
}
