package emberforge.skillranks;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import org.bukkit.configuration.ConfigurationSection;

/** Everything from config.yml, checked. A bad value is reported and replaced by its default. */
public record Settings(Map<Tier, Integer> thresholds, double maxPerKill, double gap, double lossMultiplier,
                       double maxClimbPerDay, List<Double> repeatWorth, int minPlaytimeMinutes, boolean blockSameIp,
                       Set<String> ignoredWorlds, boolean showPoints, String leaderboardChannel, int playersPerTier,
                       int leaderboardSeconds, boolean rolesEnabled, String roleName) {

    private static final int[] DEFAULT_POINTS = {0, 200, 350, 550, 800, 1100};

    public static Settings load(ConfigurationSection c, Consumer<String> warn) {
        String roleName = c.getString("discord.roles.name", "%tier% Tier");
        if (!roleName.contains("%tier%") || roleName.length() > 90) {
            warn.accept("discord.roles.name must contain %tier% and be under 90 characters; using \"%tier% Tier\".");
            roleName = "%tier% Tier";
        }
        String channel = String.valueOf(c.get("discord.leaderboard.channel-id", "")).trim();
        if (!channel.isEmpty() && !channel.matches("\\d{15,20}")) {
            warn.accept("discord.leaderboard.channel-id is not a channel ID; the leaderboard is off.");
            channel = "";
        }
        return new Settings(thresholds(c, warn),
                number(c, "points.max-per-kill", 40, 1, 10_000, warn),
                number(c, "points.gap", 800, 50, 100_000, warn),
                number(c, "points.loss-multiplier", 1, 0, 10, warn),
                number(c, "points.max-climb-per-day", 75, 1, 1_000_000, warn),
                repeatWorth(c, warn),
                (int) number(c, "anti-farm.victim-min-playtime-minutes", 30, 0, 1_000_000, warn),
                c.getBoolean("anti-farm.block-same-ip", true),
                Set.copyOf(c.getStringList("ignored-worlds")),
                c.getBoolean("show-points-after-kill", true),
                channel,
                (int) number(c, "discord.leaderboard.players-per-tier", 25, 1, 100, warn),
                (int) number(c, "discord.leaderboard.update-seconds", 60, 15, 86_400, warn),
                c.getBoolean("discord.roles.enabled", false),
                roleName);
    }

    public Tier tier(double points) {
        Tier best = Tier.F;
        for (Tier t : Tier.values()) {
            if (points >= thresholds.get(t)) {
                best = t;
            }
        }
        return best;
    }

    /** Fewest different days on which a new player can reach S. */
    public int daysToS() {
        return (int) Math.ceil(thresholds.get(Tier.S) / maxClimbPerDay);
    }

    private static Map<Tier, Integer> thresholds(ConfigurationSection c, Consumer<String> warn) {
        Map<Tier, Integer> map = new EnumMap<>(Tier.class);
        Map<Tier, Integer> defaults = new EnumMap<>(Tier.class);
        int last = -1;
        boolean ok = true;
        for (Tier t : Tier.values()) {
            int standard = DEFAULT_POINTS[t.ordinal()];
            defaults.put(t, standard);
            Object raw = c.get("tiers." + t.name(), standard);
            int value = raw instanceof Number n ? n.intValue() : -1;
            ok &= value > last && (t != Tier.F || value == 0);
            last = value;
            map.put(t, value);
        }
        if (!ok) {
            warn.accept("tiers must be numbers that go up from F: 0 to S; using the default tiers.");
        }
        return Map.copyOf(ok ? map : defaults);
    }

    private static List<Double> repeatWorth(ConfigurationSection c, Consumer<String> warn) {
        List<?> raw = c.getList("anti-farm.repeat-kill-worth", List.of(1.0, 0.5, 0.25));
        List<Double> out = new ArrayList<>();
        for (Object o : raw) {
            if (!(o instanceof Number n) || !(n.doubleValue() >= 0 && n.doubleValue() <= 1)) {
                warn.accept("anti-farm.repeat-kill-worth must be numbers from 0 to 1; using [1.0, 0.5, 0.25].");
                return List.of(1.0, 0.5, 0.25);
            }
            out.add(n.doubleValue());
        }
        return List.copyOf(out);
    }

    private static double number(ConfigurationSection c, String path, double standard, double min, double max, Consumer<String> warn) {
        Object raw = c.get(path, standard);
        if (raw instanceof Number n && n.doubleValue() >= min && n.doubleValue() <= max) {
            return n.doubleValue();
        }
        warn.accept(path + " must be a number from " + min + " to " + max + "; using " + standard + ".");
        return standard;
    }
}
