package emberforge.skillranks;

/**
 * One player's record. Never changes once made, so Discord's threads can read it safely.
 *
 * @param deaths      deaths to other players
 * @param otherDeaths deaths to mobs, falls, lava and so on; shown but never cost points
 * @param day         the day (days since 1970) that dayStart belongs to
 * @param dayStart    points the player had when that day began
 */
public record PlayerStats(String name, double points, int kills, int deaths, int otherDeaths, long day, double dayStart) {

    public static PlayerStats fresh(String name, long today) {
        return new PlayerStats(name, 0, 0, 0, 0, today, 0);
    }

    /** Points as shown to players. */
    public int shownPoints() {
        return (int) Math.floor(points);
    }

    /** Kills per death; with no deaths yet it is simply the kills. */
    public double kd() {
        return kills / (double) Math.max(1, deaths);
    }

    PlayerStats onDay(long today) {
        return day == today ? this : new PlayerStats(name, points, kills, deaths, otherDeaths, today, points);
    }

    PlayerStats withPoints(double value) {
        return new PlayerStats(name, value, kills, deaths, otherDeaths, day, dayStart);
    }

    PlayerStats withName(String value) {
        return new PlayerStats(value, points, kills, deaths, otherDeaths, day, dayStart);
    }

    PlayerStats plusKill() {
        return new PlayerStats(name, points, kills + 1, deaths, otherDeaths, day, dayStart);
    }

    PlayerStats plusDeath() {
        return new PlayerStats(name, points, kills, deaths + 1, otherDeaths, day, dayStart);
    }

    PlayerStats plusOtherDeath() {
        return new PlayerStats(name, points, kills, deaths, otherDeaths + 1, day, dayStart);
    }
}
