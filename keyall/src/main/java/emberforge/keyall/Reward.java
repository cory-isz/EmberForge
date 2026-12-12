package emberforge.keyall;

import java.util.List;

/** One possible keyall reward: its config id, the name shown to players and the console commands it runs. */
public record Reward(String id, String display, List<String> commands) {

    public Reward {
        commands = List.copyOf(commands);
    }

    /** The commands with %player% (and %uuid%) filled in, without a leading slash. */
    public List<String> commandsFor(String playerName, String uuid) {
        return commands.stream()
                .map(c -> c.replace("%player%", playerName).replace("%uuid%", uuid))
                .map(c -> c.startsWith("/") ? c.substring(1) : c)
                .toList();
    }
}
