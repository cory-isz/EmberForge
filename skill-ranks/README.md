# SkillRanks

Paper 1.21.11 plugin (Java 21 or newer). Counts player kills and deaths and ranks everyone F, D, C, B, A or S. DiscordSRV is optional.

## How ranks work
- Everyone starts in F with 0 points the moment they join.
- A kill against someone with the same points gives 20. Stronger players give up to 40, weaker ones close to 0. The victim loses the same amount, never below 0.
- Tiers: D 200, C 350, B 550, A 800, S 1100.
- A player can climb at most 75 points a day, so S takes at least 15 days.
- No points for: a 4th kill of the same player within 24 hours (2nd and 3rd are worth half and a quarter), a victim with under 30 minutes on the server, or a victim on the same connection. These still count as kills and deaths.
- Dying to mobs, falls or lava costs no points, unless a player hit you just before.
- Kills by someone in creative don't count.

Everything above can be changed in `plugins/SkillRanks/config.yml`, then `/rank reload`.

## Commands
- `/rank`, `/rank <player>`, `/rank top [page]`, `/rank help`
- Staff (`skillranks.admin`, ops by default): `/rank set <player> <points>`, `/rank reset <player>`, `/rank reload`

## Discord
Uses the bot DiscordSRV already runs.
- **/stats** needs no setup. If it doesn't show up, re-invite the bot with the `applications.commands` scope.
- **Leaderboard:** lists every tier from S to F with its players and their kills, in one message that keeps itself up to date. Put a channel ID in `discord.leaderboard.channel-id`. The bot needs View Channel, Send Messages and Embed Links there.
- **Tier roles:** set `discord.roles.enabled: true` and give the bot Manage Roles. It makes the six roles itself. Players link with `/discord link` in game.

## Updating from 1.0.0
Swap the jar and restart. The old config and player data work as they are: an `E` line and `leaderboard.size` in the config are ignored, and E tier players count as F until 200 points. The leaderboard message already in Discord is reused.

## Building
Download `DiscordSRV-Build-1.30.6.jar` from DiscordSRV's GitHub releases, then:

    mvn install:install-file -Dfile=DiscordSRV-Build-1.30.6.jar -DgroupId=com.discordsrv -DartifactId=discordsrv -Dversion=1.30.6 -Dpackaging=jar
    mvn package
