# MinimapBlock 1.0.0

Turns off Xaero's Minimap for every player on a Paper server. Xaero's World Map keeps working.

## Install
1. Put `MinimapBlock-1.0.0.jar` in the server's `plugins/` folder (Paper 1.21.11, Java 21 or newer).
2. Restart the server. Players install nothing.
3. Check it with `/minimapblock status`.

## How it works
- **Blocking:** when someone joins, the server sends them the "no minimap" code that the mod's author publishes for
  servers. The minimap turns itself off until they leave. World Map doesn't react to that code. It shows as one
  empty chat line per join, for everyone.
- **Detecting:** both mods tell the server they're there, each under its own name. The plugin only looks at the
  minimap's name, so World Map and other mods are never logged or kicked.

## Settings (`plugins/MinimapBlock/config.yml`, then `/minimapblock reload`)
| Setting | Default | What it does |
|---|---|---|
| `hide-minimap` | `true` | Sends the code to everyone |
| `when-detected` | `log` | `none`, `log` (console) or `kick` anyone whose game reports the minimap |
| `kick-message` | | Shown on a kick |

`/minimapblock status` lists who reports which Xaero mod. Both commands need `minimapblock.admin` (ops by default).
No one is exempt from the block, staff included.

## Limits
- A server only knows what a player's game tells it. A modified game, or an add-on made to ignore the code, can keep
  the minimap on and hide it from the server. No plugin can fully stop that.
- With both mods installed, World Map still shows nearby mobs and players as dots, because the switched-off minimap
  mod feeds them to it. `when-detected: kick` prevents that by not letting the minimap mod in at all.
- Other minimaps (JourneyMap, VoxelMap and so on) aren't touched.
- The minimap ignores the code if the server itself seems to run the minimap mod, so don't add a plugin that
  pretends to.

## Building
`mvn package` in this folder. `client-test/` and `ci/` run a real Minecraft client with the real mods on GitHub Actions.
