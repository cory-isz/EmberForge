package emberforge.dynamicbosses;

import java.util.ArrayList;
import java.util.List;

/** Everything in config.yml. */
record Settings(
    boolean scheduleEnabled, long intervalMillis, long retryMillis,
    List<String> worlds, int minDistance, int maxDistance, int maxAttempts, int biomeProbes,
    double leash, int despawnTicks, double aggroRange, double bossbarRange, int attackGap,
    double extraPlayerRange, double extraPlayerHealth,
    boolean worldGuard, boolean griefPrevention, boolean safeInside,
    double minShare, double luck
) {

    static Settings read(Section root) {
        Section schedule = root.sub("schedule");
        Section spawn = root.sub("spawn");
        Section boss = root.sub("boss");
        Section protection = root.sub("protection");
        Section loot = root.sub("loot");

        List<String> worlds = new ArrayList<>();
        for (Object o : spawn.list("worlds")) worlds.add(String.valueOf(o));

        int min = spawn.integer("min-distance", 0, 1_000_000);
        int max = spawn.integer("max-distance", 1, 1_000_000);
        if (max < min) {
            spawn.bad("max-distance", max, "must not be smaller than min-distance");
            max = Math.max(min, 3000);
        }
        return new Settings(
            schedule.bool("enabled"),
            Math.round(schedule.num("interval-minutes", 1, 525_600) * 60_000),
            Math.round(schedule.num("retry-minutes", 0.1, 1440) * 60_000),
            List.copyOf(worlds), min, max,
            spawn.integer("max-attempts", 1, 500),
            spawn.integer("biome-probes", 50, 50_000),
            boss.num("leash-distance", 10, 500),
            (int) Math.round(boss.num("despawn-minutes", 0.1, 10_000) * 1200),
            boss.num("aggro-range", 5, 100),
            boss.num("bossbar-range", 5, 200),
            boss.integer("attack-gap-ticks", 0, 1200),
            boss.num("extra-player-range", 5, 200),
            boss.num("extra-player-health", 0, 10),
            protection.bool("worldguard"),
            protection.bool("griefprevention"),
            protection.bool("safe-inside"),
            loot.num("min-share", 0, 1),
            loot.num("luck", 0, 100));
    }
}
