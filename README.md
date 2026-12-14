# EmberForge

Lightweight Paper plugins for SMP servers. Download them from [Modrinth](https://modrinth.com/organization/emberforge).

| Plugin | What it does | Minecraft | Download |
|---|---|---|---|
| [Admin GUI Panel](admingui-panel) | A clickable admin panel plus TPA, teams, economy, auctions, quests, RTP, warps, kits and staff tools | 1.21 – 26.3 | [Modrinth](https://modrinth.com/plugin/admingui-panel) |
| [LagSweep](lagsweep) | Clears ground items, arrows and XP orbs on a timer, with a countdown, boss bar, item protection and a Lost & Found to get items back | 1.21 – 26.3 | [Modrinth](https://modrinth.com/plugin/lagsweep) |
| [EndReset](endreset) | Reset the dragon fight, find eggs (even on offline players), reserve or hand out the egg, and lock the End for a set time | 1.21 – 26.3 | [Modrinth](https://modrinth.com/plugin/endreset) |
| [LungeTweaks](lungetweaks) | Fully configurable spear Lunge (hunger, push, durability, enchanting), plus vanilla attribute swapping | 1.21.11 – 26.3 | [Modrinth](https://modrinth.com/plugin/lungetweaks) |
| [InstantXP](instantxp) | XP goes straight into your XP bar, no orbs on the ground | 1.21 – 26.3 | [Modrinth](https://modrinth.com/plugin/instantxp-paper) |
| [KeyAll](keyall) | Gives everyone online a random crate key on a timer, with set chances per key, a countdown and `/keyall now` | 1.21 – 26.3 | Not published |

All plugins run on Paper (and forks like Purpur) with Java 21 or newer.

## Building

You need Java 21 or newer. Gradle downloads everything else, including the JDK 25 used to compile.

```bash
./gradlew build
```

Each plugin's jar ends up in `<plugin>/build/libs/`. To build just one, run for example `./gradlew :lagsweep:build`.

Every plugin is compiled against the oldest Minecraft version it supports, so one jar works on all the versions listed above.

## Reporting problems

Open an issue with your Paper version, the plugin version and the error from the server console.

## License

The source is public so you can read it and build it for your own server, but it is **not** open source: all rights are reserved. See [LICENSE](LICENSE). Please don't re-upload these plugins anywhere.
