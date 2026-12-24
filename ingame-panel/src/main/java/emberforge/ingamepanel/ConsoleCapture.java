package emberforge.ingamepanel;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.Logger;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Property;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.ArrayDeque;
import java.util.List;
import java.util.regex.Pattern;

/** Copies every console line into a buffer the panel can stream. */
public final class ConsoleCapture extends AbstractAppender {
    private static final int HISTORY = 400;
    private static final int MAX_LINE = 1000;
    private static final Pattern ANSI = Pattern.compile("\u001B\\[[;\\d]*[A-Za-z]");
    private static final Pattern SECTION = Pattern.compile("\u00A7[0-9A-FK-ORXa-fk-orx]");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss").withZone(ZoneId.systemDefault());

    private final ArrayDeque<String> history = new ArrayDeque<>();
    private final List<String> pending = new ArrayList<>();

    public ConsoleCapture() {
        super("IngamePanelCapture", null, null, true, Property.EMPTY_ARRAY);
    }

    public void attach() {
        start();
        ((Logger) LogManager.getRootLogger()).addAppender(this);
    }

    public void detach() {
        ((Logger) LogManager.getRootLogger()).removeAppender(this);
        stop();
    }

    @Override
    public void append(LogEvent event) {
        String msg = event.getMessage() == null ? "" : event.getMessage().getFormattedMessage();
        if (msg == null) msg = "";
        String logger = event.getLoggerName() == null ? "" : event.getLoggerName();
        // Plugin loggers are named after the plugin; Minecraft's own loggers are class names.
        if (!logger.isEmpty() && logger.indexOf('.') < 0 && !logger.equals("Minecraft")
                && !msg.startsWith("[" + logger + "]")) {
            msg = "[" + logger + "] " + msg;
        }
        String head = "[" + TIME.format(Instant.ofEpochMilli(event.getTimeMillis())) + " "
                + event.getLevel().name() + "]: ";
        List<String> lines = new ArrayList<>();
        for (String part : msg.split("\n")) lines.add(clean(head + part));
        Throwable t = event.getThrown();
        if (t != null) {
            lines.add(clean(head + t));
            StackTraceElement[] st = t.getStackTrace();
            for (int n = 0; n < Math.min(st.length, 25); n++) lines.add(clean("    at " + st[n]));
        }
        synchronized (this) {
            for (String line : lines) {
                history.addLast(line);
                if (history.size() > HISTORY) history.removeFirst();
                pending.add(line);
            }
            if (pending.size() > HISTORY) pending.subList(0, pending.size() - HISTORY).clear();
        }
    }

    private static String clean(String s) {
        s = ANSI.matcher(s).replaceAll("");
        s = SECTION.matcher(s).replaceAll("");
        s = s.replace("\r", "").replace("\t", "    ");
        return s.length() > MAX_LINE ? s.substring(0, MAX_LINE) + "..." : s;
    }

    public synchronized List<String> history() { return new ArrayList<>(history); }

    public synchronized List<String> drainPending() {
        if (pending.isEmpty()) return List.of();
        List<String> out = new ArrayList<>(pending);
        pending.clear();
        return out;
    }
}
