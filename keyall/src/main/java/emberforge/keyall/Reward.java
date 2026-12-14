package emberforge.keyall;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** One possible keyall reward: its config id, the name shown to players and the console commands it runs. */
public record Reward(String id, String display, List<String> commands) {

    /** "@a" as a whole word, so commands written for everyone can be run for one player. */
    private static final Pattern ALL = Pattern.compile("(?<!\\S)@a(?!\\S)");

    public Reward {
        commands = List.copyOf(commands);
    }

    /**
     * The commands for one player, without a leading slash: %player% and a standalone @a
     * become the player's name, and %uuid% their UUID.
     */
    public List<String> commandsFor(String playerName, String uuid) {
        String name = Matcher.quoteReplacement(playerName);
        return commands.stream()
                .map(c -> c.replace("%player%", playerName).replace("%uuid%", uuid))
                .map(c -> ALL.matcher(c).replaceAll(name))
                .map(c -> c.startsWith("/") ? c.substring(1) : c)
                .toList();
    }
}
