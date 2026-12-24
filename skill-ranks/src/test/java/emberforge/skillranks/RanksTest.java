package emberforge.skillranks;

import static org.junit.jupiter.api.Assertions.*;

import java.io.File;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class RanksTest {
    static final UUID A = new UUID(0, 1);
    static final UUID B = new UUID(0, 2);
    static final long DAY_MS = Ranks.REPEAT_WINDOW_MS;
    Ranks ranks;

    static Settings settings(String yaml) {
        List<String> warnings = new ArrayList<>();
        Settings s = Settings.load(yaml(yaml), warnings::add);
        assertEquals(List.of(), warnings);
        return s;
    }

    static YamlConfiguration yaml(String text) {
        YamlConfiguration y = new YamlConfiguration();
        assertDoesNotThrow(() -> y.loadFromString(text));
        return y;
    }

    @BeforeEach
    void setUp() {
        ranks = new Ranks(settings(""));
    }

    Ranks.KillResult kill(UUID k, UUID v, long now) {
        return ranks.kill(k, "k" + k.getLeastSignificantBits(), v, "v" + v.getLeastSignificantBits(), null, now, now / DAY_MS);
    }

    @Test
    void shippedConfigIsCleanAndMatchesTheDefaults() {
        YamlConfiguration shipped = YamlConfiguration.loadConfiguration(new InputStreamReader(
                getClass().getResourceAsStream("/config.yml"), StandardCharsets.UTF_8));
        List<String> warnings = new ArrayList<>();
        assertEquals(settings(""), Settings.load(shipped, warnings::add));
        assertEquals(List.of(), warnings);
        assertEquals(15, settings("").daysToS());
    }

    @Test
    void everyoneStartsInFOnceOnly() {
        assertTrue(ranks.join(A, "Alpha", 0));
        assertEquals(Tier.F, ranks.settings().tier(ranks.get(A).points()));
        ranks.setPoints(A, 400, 0);
        assertFalse(ranks.join(A, "Alpha", 1));
        assertEquals(400, ranks.get(A).points());
    }

    @Test
    void tierEdges() {
        Settings s = ranks.settings();
        assertEquals(Tier.F, s.tier(74.99));
        assertEquals(Tier.F, s.tier(199.9));
        assertEquals(Tier.D, s.tier(200));
        assertEquals(Tier.A, s.tier(1099.9));
        assertEquals(Tier.S, s.tier(1100));
        assertEquals(Tier.S, s.tier(9999));
    }

    @Test
    void strongerVictimsAreWorthMore() {
        double weak = Ranks.worth(800, 0, 40, 800);
        double equal = Ranks.worth(800, 800, 40, 800);
        double strong = Ranks.worth(0, 800, 40, 800);
        assertEquals(20, equal, 1e-9);
        assertTrue(weak < 4 && strong > 36, weak + " " + strong);
        assertEquals(40, weak + strong, 1e-9);
    }

    @Test
    void victimLosesWhatTheKillWasWorthButNeverBelowZero() {
        ranks.join(A, "Alpha", 0);
        ranks.join(B, "Beta", 0);
        assertEquals(0, kill(A, B, 0).lost());
        ranks.reset(A, 0);
        ranks.setPoints(A, 300, 0);
        ranks.setPoints(B, 300, 0);
        Ranks.KillResult r = kill(A, B, 0);
        assertEquals(20, r.gained(), 1e-9);
        assertEquals(20, r.lost(), 1e-9);
        assertEquals(1, ranks.get(A).kills());
        assertEquals(2, ranks.get(B).deaths());
    }

    @Test
    void repeatKillsFadeToNothingAndComeBackAfterADay() {
        double first = kill(A, B, 0).gained();
        assertEquals(20, first, 1e-9);
        assertTrue(kill(A, B, 1).gained() < 10.01);
        assertTrue(kill(A, B, 2).gained() < 5.01);
        for (int i = 3; i < 50; i++) {
            Ranks.KillResult r = kill(A, B, i);
            assertEquals(Ranks.Outcome.REPEAT, r.outcome());
            assertEquals(0, r.gained());
            assertEquals(0, r.lost());
        }
        assertEquals(50, ranks.get(A).kills());
        assertEquals(Ranks.Outcome.SCORED, kill(A, B, DAY_MS).outcome());
    }

    @Test
    void blockedKillsCountButMoveNoPoints() {
        ranks.join(B, "Beta", 0);
        ranks.setPoints(B, 500, 0);
        for (Ranks.Outcome why : List.of(Ranks.Outcome.SAME_IP, Ranks.Outcome.NEW_PLAYER)) {
            Ranks.KillResult r = ranks.kill(A, "a", B, "b", why, 0, 0);
            assertEquals(why, r.outcome());
            assertEquals(0, r.gained());
        }
        assertEquals(2, ranks.get(A).kills());
        assertEquals(500, ranks.get(B).points());
        assertEquals(20 * 2, 2 * Ranks.worth(0, 0, 40, 800));
        assertEquals(Ranks.Outcome.SCORED, kill(A, B, 0).outcome(), "blocked kills must not use up the repeat allowance");
    }

    /** The promise to the server owner: even killing an endless line of S players, S takes 15 different days. */
    @Test
    void nobodyReachesSInADay() {
        long victim = 100;
        int days = 0;
        while (ranks.get(A) == null || ranks.settings().tier(ranks.get(A).points()) != Tier.S) {
            double before = ranks.get(A) == null ? 0 : ranks.get(A).points();
            for (int i = 0; i < 1000; i++) {
                UUID v = new UUID(1, victim++);
                ranks.join(v, "x", days);
                ranks.setPoints(v, 3000, days);
                ranks.kill(A, "a", v, "x", null, days * DAY_MS + i, days);
            }
            assertTrue(ranks.get(A).points() - before <= 75 + 1e-9);
            if (days == 0) {
                assertEquals(Tier.F, ranks.settings().tier(ranks.get(A).points()));
            }
            days++;
        }
        assertEquals(15, days);
    }

    @Test
    void farmingBeginnersStallsFarBelowS() {
        for (int day = 0; day < 365; day++) {
            for (int v = 0; v < 5; v++) { // the same five F-tier friends, three paying kills each, every day
                for (int i = 0; i < 3; i++) {
                    kill(A, new UUID(2, v), day * DAY_MS + i);
                }
            }
            for (int d = 0; d < 6; d++) { // and six deaths a day to equals
                UUID rival = new UUID(3, d);
                ranks.join(rival, "r", day);
                ranks.setPoints(rival, ranks.get(A).points(), day);
                kill(rival, A, day * DAY_MS + 10 + d);
            }
        }
        assertTrue(ranks.get(A).points() < 350, "got " + ranks.get(A).points());
    }

    @Test
    void lossesAfterTheDailyLimitCanBeWonBack() {
        for (int i = 0; i < 10; i++) {
            kill(A, new UUID(4, i), i);
        }
        assertEquals(75, ranks.get(A).points(), 1e-9);
        assertEquals(Ranks.Outcome.DAILY_LIMIT, kill(A, new UUID(4, 50), 60).outcome());
        kill(B, A, 100);
        assertTrue(ranks.get(A).points() < 75);
        for (int i = 60; i < 70; i++) {
            kill(A, new UUID(4, i), i);
        }
        assertEquals(75, ranks.get(A).points(), 1e-9);
    }

    @Test
    void sortingAndLookup() {
        ranks.join(A, "Zed", 0);
        ranks.join(B, "Amy", 0);
        ranks.setPoints(A, 10, 0);
        assertEquals("Zed", ranks.top().get(0).name());
        assertEquals(2, ranks.place(ranks.get(B)));
        assertEquals(A, ranks.find("zED"));
        assertNull(ranks.find("nobody"));
    }

    @Test
    void savesAndLoadsEverything(@TempDir Path dir) throws Exception {
        kill(A, B, 5);
        kill(A, B, 6);
        ranks.otherDeath(B, ".Bedrock Name", 0);
        File f = dir.resolve("sub/data.yml").toFile();
        Storage.write(f, Storage.toText(ranks));
        Ranks back = new Ranks(ranks.settings());
        Storage.load(f, back);
        assertEquals(ranks.all(), back.all());
        assertEquals(ranks.recentKills(), back.recentKills());
        assertEquals(ranks.kill(A, "a", B, "b", null, 7, 0), back.kill(A, "a", B, "b", null, 7, 0));
        Storage.write(f, Storage.toText(ranks)); // overwriting works too
        Storage.write(f, Storage.toText(new Ranks(ranks.settings())));
        Storage.load(f, new Ranks(ranks.settings())); // nobody yet
    }

    @Test
    void brokenDataIsRefused(@TempDir Path dir) throws Exception {
        for (String bad : List.of("", "players: [", "players:\n  nonsense: {points: 3}\n")) {
            Path f = Files.writeString(dir.resolve("data.yml"), bad);
            assertThrows(InvalidConfigurationException.class, () -> Storage.load(f.toFile(), new Ranks(ranks.settings())), bad);
        }
    }

    /** The files a server that ran 1.0.0 has: a config with an E line, and a player who was in E. */
    @Test
    void filesFrom100StillWork() throws Exception {
        List<String> warnings = new ArrayList<>();
        Settings old = Settings.load(YamlConfiguration.loadConfiguration(new File("ci/from-1.0.0/config.yml")), warnings::add);
        assertEquals(settings(""), old);
        assertEquals(List.of(), warnings);
        Storage.load(new File("ci/from-1.0.0/data.yml"), ranks);
        PlayerStats s = ranks.get(ranks.find("Old_Timer"));
        assertEquals(new PlayerStats("Old_Timer", 100.5, 9, 2, 1, 20446, 60), s);
        assertEquals(Tier.F, old.tier(s.points()));
    }

    @Test
    void badConfigFallsBackWithAWarning() {
        for (String bad : List.of("tiers: {F: 5}", "tiers: {D: 400}", "tiers: {S: lots}", "points: {gap: 0}",
                "points: {max-climb-per-day: -1}", "points: {max-per-kill: abc}", "anti-farm: {repeat-kill-worth: [2]}",
                "discord: {leaderboard: {channel-id: general}}", "discord: {roles: {name: Rank}}")) {
            List<String> warnings = new ArrayList<>();
            assertEquals(settings(""), Settings.load(yaml(bad), warnings::add), bad);
            assertEquals(1, warnings.size(), bad);
        }
        assertEquals("123456789012345678", settings("discord: {leaderboard: {channel-id: 123456789012345678}}").leaderboardChannel());
    }
}
