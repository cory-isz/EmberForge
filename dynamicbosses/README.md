# DynamicBosses

Three roaming world bosses for any SMP: the Runestone Warden (golem), the Hornbreaker (minotaur) and the Frostmaw (yeti).
One boss appears every 6 hours while players are online, 500 to 3000 blocks from one of them, in its own biome.

## Install

1. Put `DynamicBosses-1.3.0.jar` in `plugins/`. It runs on **Paper 1.21.11 – 26.3** with Java 21 or newer.
2. For the custom models, also add [BetterModel](https://modrinth.com/plugin/bettermodel) **3.8.0** (free, covers the same versions, **needs Java 25**). The models are copied into it automatically.
3. Restart. Settings are in `config.yml`, `bosses.yml` and `messages.yml` (every text players see); `/bosses reload` applies them, even during a fight.

Without BetterModel the bosses are an iron golem, a zombified piglin and a polar bear, with exactly the same fight.
WorldGuard, GriefPrevention and CraftEngine are optional and found automatically.

## Resource pack: one pack for everything

With the models, players need a resource pack. The free CraftEngine can merge BetterModel's pack into its own and send just that one.
Use [CraftEngine](https://modrinth.com/plugin/craftengine) (tested: 26.12, free edition).

1. Install BetterModel, CraftEngine and DynamicBosses, start the server once, and wait until it is up.
2. In `plugins/CraftEngine/config.yml`:
   - Under `merge-external-zip-files`, check that `"BetterModel/build.zip"` is listed. It is by default.
   - Set `kick-if-declined: false`. **The default kicks everyone who declines the pack.**
   - Under `self-host`, set `ip` to your server's public address if players can't download the pack with `auto`.
3. Leave `pack-type: zip` in `plugins/BetterModel/config.yml` as it is.
4. Run `/ce reload`, then `/ce reload pack`. Players who join now get the one merged pack.
5. Run `/ce reload pack` again after every change to a model or after updating BetterModel. A restart alone does **not** rebuild it.

**Using another pack too?** Add its zip to the same `merge-external-zip-files` list, and stop its plugin (and `resource-pack=` in `server.properties`) from sending it.

**Not using CraftEngine?** Host `plugins/BetterModel/build.zip` yourself and put its link and SHA-1 in `resource-pack=` and `resource-pack-sha1=` in `server.properties`.

**Declining the pack** is fine: that player sees the vanilla mob instead of the model. Every attack also shows its danger area with particles and plays a sound.

## Commands

| Command | What it does | Permission | Default |
|---|---|---|---|
| `/bosses info` | Current boss, health and rough direction, or the time until the next one | `dynamicbosses.info` | everyone |
| `/bosses claim` | Get saved loot | `dynamicbosses.claim` | everyone |
| `/bosses spawn <boss> [here\|natural\|x y z [world]]` | Spawn at you, at a random fitting spot, or at coordinates | `dynamicbosses.spawn` | op |
| `/bosses kill` | Remove the boss, without loot | `dynamicbosses.kill` | op |
| `/bosses reload` | Reload all configs | `dynamicbosses.reload` | op |
| `/bosses gui` | Change every setting in a menu | `dynamicbosses.gui` | op |
| `/bosses log` | The last 20 events | `dynamicbosses.log` | op |

`dynamicbosses.use` allows the command at all (everyone). `dynamicbosses.coords` adds exact coordinates to `info` (op).

## Settings menu

`/bosses gui` changes everything in `config.yml`, `bosses.yml` and `messages.yml` from inside the game. Changes work right away.

- **Numbers:** left / right click for more / less, with shift for bigger steps, `Q` to type one in chat.
- **Texts, colours, sounds:** click, then type in chat. Right click a sound to hear it, or a message to turn it off.
- **`F`** puts a setting back to its default.
- **Drops:** click an item in your own inventory to add it, enchantments and name included. You keep the item.
- **New bosses:** "Copy this boss" or "New golem / minotaur / yeti". They use one of the three fights.
- A value that isn't allowed is refused, and nothing is saved. The files from before the first change since the last start are kept as `<file>.backup`.

Loot commands run from the console, so give `dynamicbosses.gui` only to people you trust.

## The fights

| | Golem, 500 HP | Minotaur, 400 HP | Yeti, 450 HP |
|---|---|---|---|
| **Attacks** | Slam, Backhand | Chop (disables shields), Sweep | Pound (slowness), Swipe (freezing) |
| **Special** | 3 rune rings: jump over each one | Charge: step aside | Ice spikes: leave the marked ground |
| **Weak to** | Pickaxes 2x; +50% for 4 s after the rings | Bait the charge into a wall: 5 s stun, 2x damage | Fire +50%, and it stops healing for 5 s |
| **Watch out** | Arrows do half damage | 25% faster below 30% health | Heals on snow and ice |

Damage values are for unarmoured players. Armour and shields help as usual.

## Messages

Every text players see is in `messages.yml`. Colours use [MiniMessage](https://docs.papermc.io/adventure/minimessage/format/) such as `<red>`, not `&c`. An empty text (`""`) turns a message off.
A boss can have its own spawn, defeat and leave text:

```yaml
per-boss:
  yeti:
    spawn: "<aqua>The air turns cold...<newline><boss><aqua> is <direction>!"
```

The spawn message shows the coordinates. For a hunt with only a rough direction, remove `<x> <y> <z>` from it. The defeat, leave and `info` texts can use them too, plus `<world>`.

Boss names are in `bosses.yml`. Replies to admin commands and the console stay in English.

## Loot

You need at least 5% of the damage; more damage means better chances and amounts. Loot goes straight to your inventory. If you are offline, dead or full, it waits for `/bosses claim`.
In `bosses.yml`, each entry is one of:

```yaml
- {type: item, item: "diamond_sword[enchantments={sharpness:5}]", amount: "1-2", chance: 50}
- {type: command, command: "experience add %player% 500 points", chance: 100}
- {type: craftengine, item: "default:topaz", amount: 3, chance: 25}
```

## Model credits

All three models are by **yair**, licensed under [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/).

| File | Original |
|---|---|
| `db_golem.bbmodel` | [Runestone Warden Golem](https://blockbenchworkshop.com/model/yair/runestone-warden-golem) |
| `db_minotaur.bbmodel` | [Hornbreaker Minotaur](https://blockbenchworkshop.com/model/yair/hornbreaker-minotaur) |
| `db_yeti.bbmodel` | [Frostmaw Yeti Alpha](https://blockbenchworkshop.com/model/yair/frostmaw-yeti-alpha) |

**Changes:** the files were renamed. Nothing inside them was modified.

## Animations and hit frames

Read from the files. Sizes are the resting pose, in blocks (16 px = 1 block). The hit frame is when the fist or axe
lands (or sweeps across the front), found by replaying the bones. The attack damage is timed to it.

| Model | Width × height | Cubes | `idle` | `walk` | `attack_1` | `attack_2` | `special` | `death` |
|---|---|---|---|---|---|---|---|---|
| Golem | 3.0 × 3.7 | 297 | 4.0 s | 2.4 s | 2.4 s | 2.0 s | 3.6 s | 3.2 s |
| Minotaur | 2.5 × 4.3 | 238 | 3.2 s | 1.6 s | 1.9 s | 1.9 s | 3.4 s | 3.4 s |
| Yeti | 2.8 × 4.1 | 258 | 3.6 s | 2.0 s | 2.2 s | 1.9 s | 4.0 s | 3.6 s |

| Boss | `attack_1` hits at | `attack_2` hits at | `special` |
|---|---|---|---|
| Golem | 1.25 s, both fists reach the ground (Slam) | 0.95 s, right fist crosses the front (Backhand) | arms up from 0.9 to 3.1 s while the rune rings pulse; rings leave at 1.2, 1.9 and 2.6 s |
| Minotaur | 1.00 s, axe reaches the ground (Chop) | 0.95 s, axe crosses the front (Sweep) | two stomps, head down by 1.2 s, charge from 1.5 s |
| Yeti | 1.15 s, both hands reach the ground (Pound) | 0.95 s, right claw crosses the front (Swipe) | chest beating, arms thrown up at 2.5 s, when the spikes erupt (warning at 1.5 s) |

## Test results

Version 1.0.0, on real local Paper servers with Java 25. BetterModel 3.8.0 was installed unless noted. Players were scripted 1.21.11 clients (through ViaVersion on 26.3).

| Test | 1.21.11 | 26.1.2 | 26.2 | 26.3 |
|---|---|---|---|---|
| Startup with BetterModel | pass | pass | pass | pass |
| Startup without BetterModel | pass (also on Java 21) | – | – | pass |
| Each boss spawns and can be killed | pass | pass | pass | pass |
| Every command, tab completion, permissions | pass | `spawn`, `kill`, `reload`, `info` | `spawn`, `kill`, `reload`, `info` | pass |
| Exact damage, loot given | pass | – | – | pass |
| Restart and crash mid-fight | pass | – | – | pass |
| Chunk unload and reload | pass | – | – | pass |
| `/bosses reload` in the middle of an attack | pass | – | – | pass |
| Broken configs, at startup and mid-fight | pass | – | – | pass |
| Boss or player dies in the middle of an attack | pass | – | – | pass |
| Automatic spawn, direction-only announcement | pass | – | – | pass |
| Weaknesses, stun, enrage, healing | pass | – | – | – |
| Chop disables shields, timed jump dodges every ring | pass* | – | – | – |
| Offline, full-inventory and crash-safe loot, CraftEngine items | pass* | – | – | – |
| WorldGuard and GriefPrevention refuse a spawn | pass* | – | – | loads |
| One merged CraftEngine pack, declining it | pass* | – | – | pass |
| No console exceptions from DynamicBosses | pass | pass | pass | pass |

– means not tested on that version. \* means tested on a build from just before the final review fixes, not repeated on the final jar.

**Version 1.1.0** (editable messages): the full test was repeated on 1.21.11 and 26.3, and custom, disabled, per-boss and broken messages were tested on 1.21.11.

**Version 1.3.0** (settings menu): 64 menu checks and the full test passed on 1.21.11 and 26.3, with a scripted player clicking and typing. Not repeated on 26.1.2 and 26.2.

### Not testable without a real player

- **Looks:** how the models, animations and ice spikes look, and whether each hit matches the swing.
- **Fight feel:** difficulty, speed, dodge timing with real ping, pathfinding on hills and in forests.
- **Lag** with many players and your other plugins.
- **Pack download** from outside your network, and on 26.x clients (tested with 1.21.11 clients only).
- **WorldGuard and GriefPrevention on 26.3** with your own regions, and CraftEngine items as loot on 26.x.

## Building

`./gradlew :dynamicbosses:build` also compiles everything against the 26.3 API as a check. Design choices are in [DECISIONS.md](DECISIONS.md).
