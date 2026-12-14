package emberforge.keyall;

/** Turns a number of seconds into short text such as "1h 5m" or "30s". */
public final class TimeFormat {

    private TimeFormat() {
    }

    public static String format(long seconds) {
        if (seconds <= 0) {
            return "0s";
        }
        long hours = seconds / 3600;
        long minutes = (seconds % 3600) / 60;
        long secs = seconds % 60;
        StringBuilder out = new StringBuilder();
        if (hours > 0) {
            out.append(hours).append('h');
        }
        if (minutes > 0) {
            if (!out.isEmpty()) out.append(' ');
            out.append(minutes).append('m');
        }
        if (secs > 0) {
            if (!out.isEmpty()) out.append(' ');
            out.append(secs).append('s');
        }
        return out.toString();
    }
}
