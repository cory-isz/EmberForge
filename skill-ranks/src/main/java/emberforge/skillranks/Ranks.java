package emberforge.skillranks;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * All players' records and the rules that change them. Only the server's main thread may change
 * anything; reading records is safe from any thread.
 */
public final class Ranks {
    static final long REPEAT_WINDOW_MS = 24L * 60 * 60 * 1000;

    /** Why a kill gave the points it did. */
    public enum Outcome { SCORED, REPEAT, SAME_IP, NEW_PLAYER, DAILY_LIMIT }

    public record KillResult(Outcome outcome, double gained, double lost, Tier killerBefore, Tier killerAfter,
                             Tier victimBefore, Tier victimAfter) { }

    private final Map<UUID, PlayerStats> players = new ConcurrentHashMap<>();
    /** killer -> victim -> times of kills in the last 24 hours */
    private final Map<UUID, Map<UUID, List<Long>>> recentKills = new HashMap<>();
    private volatile Settings settings;

    public Ranks(Settings settings) {
        this.settings = settings;
    }

    public Settings settings() {
        return settings;
    }

    void settings(Settings value) {
        settings = value;
    }

    public PlayerStats get(UUID id) {
        return players.get(id);
    }

    Map<UUID, PlayerStats> all() {
        return players;
    }

    Map<UUID, Map<UUID, List<Long>>> recentKills() {
        return recentKills;
    }

    void put(UUID id, PlayerStats stats) {
        players.put(id, stats);
    }

    /** Puts a player in F tier if they have no record yet. Returns true if they are new. */
    public boolean join(UUID id, String name, long today) {
        PlayerStats old = players.get(id);
        if (old == null) {
            players.put(id, PlayerStats.fresh(name, today));
            return true;
        }
        if (!old.name().equals(name)) {
            players.put(id, old.withName(name));
        }
        return false;
    }

    public void otherDeath(UUID id, String name, long today) {
        join(id, name, today);
        players.computeIfPresent(id, (k, s) -> s.plusOtherDeath());
    }

    /** Points for a kill before the repeat and daily limits. Stronger victims are worth more. */
    static double worth(double killerPoints, double victimPoints, double maxPerKill, double gap) {
        return maxPerKill / (1 + Math.pow(10, (killerPoints - victimPoints) / gap));
    }

    /**
     * Records a kill. The kill and death always count; points move only if {@code blocked} is null.
     *
     * @param blocked SAME_IP or NEW_PLAYER when this kill may not give points, otherwise null
     */
    public KillResult kill(UUID killerId, String killerName, UUID victimId, String victimName, Outcome blocked, long now, long today) {
        if (killerId.equals(victimId)) {
            throw new IllegalArgumentException("killer and victim are the same player");
        }
        Settings cfg = settings;
        join(killerId, killerName, today);
        join(victimId, victimName, today);
        PlayerStats killer = players.get(killerId).onDay(today).plusKill();
        PlayerStats victim = players.get(victimId).onDay(today).plusDeath();
        double killerBefore = killer.points();
        double victimBefore = victim.points();

        Outcome outcome = blocked;
        if (blocked == null) {
            double share = repeatShare(killerId, victimId, now, cfg);
            double value = share * worth(killerBefore, victimBefore, cfg.maxPerKill(), cfg.gap());
            double ceiling = Math.max(killerBefore, killer.dayStart() + cfg.maxClimbPerDay());
            double after = Math.min(killerBefore + value, ceiling);
            outcome = share <= 0 ? Outcome.REPEAT : after <= killerBefore ? Outcome.DAILY_LIMIT : Outcome.SCORED;
            killer = killer.withPoints(after);
            victim = victim.withPoints(Math.max(0, victimBefore - value * cfg.lossMultiplier()));
        }
        players.put(killerId, killer);
        players.put(victimId, victim);
        return new KillResult(outcome, killer.points() - killerBefore, victimBefore - victim.points(),
                cfg.tier(killerBefore), cfg.tier(killer.points()), cfg.tier(victimBefore), cfg.tier(victim.points()));
    }

    /** How much this kill is worth given earlier kills of the same victim, and remembers this one. */
    private double repeatShare(UUID killer, UUID victim, long now, Settings cfg) {
        List<Long> times = recentKills.computeIfAbsent(killer, k -> new HashMap<>()).computeIfAbsent(victim, k -> new ArrayList<>());
        times.removeIf(t -> now - t >= REPEAT_WINDOW_MS);
        double share = times.size() < cfg.repeatWorth().size() ? cfg.repeatWorth().get(times.size()) : 0;
        if (share > 0) { // worthless kills don't extend the wait
            times.add(now);
        }
        return share;
    }

    void forgetOldKills(long now) {
        recentKills.values().forEach(m -> {
            m.values().forEach(l -> l.removeIf(t -> now - t >= REPEAT_WINDOW_MS));
            m.values().removeIf(List::isEmpty);
        });
        recentKills.values().removeIf(Map::isEmpty);
    }

    /** Staff change. The day's climb limit then counts from the new value. */
    void setPoints(UUID id, double points, long today) {
        players.computeIfPresent(id, (k, s) ->
                new PlayerStats(s.name(), Math.max(0, points), s.kills(), s.deaths(), s.otherDeaths(), today, Math.max(0, points)));
    }

    void reset(UUID id, long today) {
        players.computeIfPresent(id, (k, s) -> PlayerStats.fresh(s.name(), today));
        recentKills.remove(id);
    }

    /** Finds a player by name, any capitals. If two records share a name, the higher one wins. */
    public UUID find(String name) {
        return players.entrySet().stream().filter(e -> e.getValue().name().equalsIgnoreCase(name))
                .max(Map.Entry.comparingByValue(Comparator.comparingDouble(PlayerStats::points)))
                .map(Map.Entry::getKey).orElse(null);
    }

    /** Everyone, best first: points, then kills, then fewer deaths, then name. */
    public List<PlayerStats> top() {
        return players.values().stream().sorted(Comparator.comparingDouble(PlayerStats::points).reversed()
                .thenComparing(Comparator.comparingInt(PlayerStats::kills).reversed())
                .thenComparingInt(PlayerStats::deaths)
                .thenComparing(PlayerStats::name, String.CASE_INSENSITIVE_ORDER)).toList();
    }

    /** Place on the list, starting at 1. */
    public int place(PlayerStats stats) {
        return top().indexOf(stats) + 1;
    }
}
