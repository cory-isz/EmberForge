# AdminGUIPanel roadmap

## Phase 1: stability and security (done in 1.16.0)
- RTP no longer loads chunks off the main thread (crash/corruption risk). Chunks load with Paper's
  async chunk loading, blocks are checked on the main thread, and players move with `teleportAsync`.
- Combat-tagged players can no longer open or use RTP.
- Removed two unused duplicate RTP systems (`FeatureManager`, `ExtraCommands`). `RtpService` is the only one.
- Passwords use salted PBKDF2 (210k iterations) hashed off the main thread. Old SHA-256 passwords
  still work and are upgraded the next time each player logs in. `/changepassword` now enforces length limits.
- Data files (`data.yml`, locations, suite data) save on a background thread, are merged per tick,
  and are written atomically (temp file + move). Everything is flushed on shutdown.
- Removed dead `StandalonePlugin`.

## Phase 2: GUI framework and messages (done in 1.17.0)
- New menu framework (`admingui.panel.gui`): `Menu`, `PagedMenu`, `ConfirmMenu`, `ItemBuilder`. Clicks are
  routed by slot, never by item name/material; drags and shift-clicks into menus are blocked.
- Custom menus from `menus/*.yml` with actions (`[player]`, `[console]`, `[menu]`, `[sound]`, ...),
  per-item permissions, PlaceholderAPI support, and optional `open-command`. `/menu` opens `menus/main.yml`.
- `messages.yml` with MiniMessage + legacy `&` codes, `<prefix>`, safe placeholders, auto-added new keys.
  `/agp reload` reloads config, messages and menus.
- Rebuilt menus: RTP, homes (coords, set-here button, confirm delete), warps, kits (preview, cooldown
  status, confirm delete), name color, ranks.
- One kit system: `/kit` and `/skit` share storage; old `/kit` kits migrated automatically (old data kept).
  Kits store inventory, armor and offhand separately (fixes armor being given twice), optional per-kit permission.
- Fixed: anyone could delete kits with `/skit delete`; staff with the ranks permission could make anyone
  (including themselves) owner; `ranks.hierarchy` in config.yml was ignored; `/namecolor` and `/ranks` did nothing.
- GUIAdminTools files renamed to `admintools.yml` / `admintools-messages.yml` (they were the same file as
  `config.yml` / `messages.yml` on Windows/macOS). Existing files are renamed automatically.
- Still using hardcoded messages (moved over in later phases): auth, TPA, staff/suite commands, GUIAdminTools.

## Phase 3: teams (done in 1.18.0)
- `/team` (aliases `/teams`, `/clan`) opens a full menu; every action also has a command (`/team help`).
- Create (optional Vault cost), invite with clickable accept/deny, open teams anyone can join, leave, kick,
  promote/demote, transfer, disband (chest items returned, bank refunded to owner).
- Roles Owner > Admin > Mod > Member > Recruit. 11 per-role permissions editable in a grid menu; you can only
  manage lower roles and only grant permissions you have.
- Team chat (`/tc`, or start a message with `!`), ally chat (`/ac`), staff spy, `[TAG]` in public chat.
- Team home with warmup (cancelled by moving or damage, blocked in combat), shared team chest (one live
  inventory, so no duping), team bank via Vault (presets or typed amounts like `2.5k`).
- Friendly fire toggle (projectiles and pets count), allies protected, ally requests, enemies (bonus XP).
- XP from player kills (anti-farm cooldown) and mobs, levels, level-up announcements.
- Upgrades bought from the bank: more members, bigger chest, XP boost. Costs and level requirements in config.
- Leaderboards by level, kills, bank and members. Browse all teams.
- PlaceholderAPI: `%adminpanel_team_name%`, `_tag`, `_role`, `_level`, `_members`, `_online`, `_kills`, `_bank`, ...
- Saved to `teams.yml` off the main thread; XP/kill stats autosave every 30 seconds.
- Automated tests (MockBukkit simulated server): team rules, permissions, friendly fire, alliances, chest,
  upgrades, saving/loading, team chat, menu clicks, kits, messages. `./gradlew test`.
- Bugs found by the tests and fixed: newly created kits couldn't be claimed until a restart; `on:`/`off:`
  message keys were read as booleans.

## Phase 4: RTP 2.0 (done in 1.19.0)
- New `rtp.yml`: every menu button is a "destination" with its own world, center, min/max distance, icon,
  slot, permission, cost, cooldown and optional biome list. Ships with Nearby / Wilderness / Far lands,
  Desert / Snowy / Jungle, Nether and End. Old `rtp.*` settings in config.yml are carried over.
- `/rtp` menu, `/rtp <destination>`, `/rtp team [destination]`, `/rtp player <name> [destination]` (staff/console).
- Countdown with action bar, cancelled by moving or taking damage; a few seconds of no damage after landing.
- Cooldowns and costs by permission tier (`adminpanel.rtp.cooldown.<tier>`, `adminpanel.rtp.cost.<tier>`), lowest
  wins; cooldowns survive restarts (`rtp-data.yml`). Costs through Vault, charged only on a successful teleport.
- Avoids WorldGuard regions, GriefPrevention claims and other teams' homes; blocked biomes (oceans by default).
- Background cache of ready-made safe spots per destination for instant teleports (re-checked before use,
  backs off for destinations that are hard to satisfy).
- Team RTP: team members near you come along to the same spot (roles configurable).
- Safer spot checks: no lava next to nether floors, no water/powder snow/cobwebs/berry bushes, no landing on trees.
- Fixed: `/rtp <anything>` used to ignore its arguments and always open the menu.
- Fixed while testing: the team-home check measured height too, so homes on mountains or in caves
  protected less land than intended.

## Phase 5a: economy, daily rewards, quests (done in 1.20.0)
- Built-in economy: `/balance`, `/pay` (amounts like `2.5k`), `/baltop`, `/eco give|take|set`. Balances in
  `economy.yml`, thread-safe, never negative, 2-decimal rounding, max balance. Registers with Vault at lowest
  priority, so EssentialsX/CMI still win if installed; all AdminGUIPanel features use whichever is active.
- `/shop` (categories from `shop.yml`, left buy / right sell / shift for stacks), `/sell` drop-off menu,
  `/sell hand`, `/sell all`, `/worth`. Only plain items sell (no names, lore, enchants, damage, plugin data).
  Warns in console if any item sells for more than it costs.
- `/daily`: reward calendar from `daily.yml`, streaks with optional grace days, loop or repeat-last after the
  final day, reset hour and timezone, join reminder with a clickable claim button.
- `/quests`: random daily and weekly quests per player from `quests.yml` pools. 12 types (break, place, kill-mob,
  kill-player, fish, craft, smelt, eat, breed, enchant, playtime, walk). Placed blocks don't count as mined,
  AFK time doesn't count, creative is ignored. Claim in the menu or auto-claim.
- Rewards everywhere: money, items, console commands, team XP.

## Auction house (done in 1.21.0)
- `/ah` (aliases `/auction`, `/auctionhouse`): browse paged listings, sort (newest, cheapest, most expensive,
  ending soon), filter by category, search by name; buying goes through a confirm screen.
- `/ah sell <price>` lists the item in hand (amounts like `2.5k`). Listing fee and sales tax (percent, both
  configurable money sinks), per-rank listing limits (`adminpanel.auction.limit.<tier>`), min/max price, item
  blacklist, creative-mode block, optional announcements.
- Your listings page (cancel), collection bin for expired/cancelled/removed items and purchases that didn't fit.
  Nothing is ever deleted. Sellers are paid even when offline and get a summary on join.
- Staff (`adminpanel.auction.admin`) can remove any listing; the item goes back to the seller.
- Saved to `auctions.yml` on every change.
- Fixed: on servers updating from an older version, new config.yml sections (teams, economy, auction...) were
  never added to the existing file, so section-based settings like per-rank limits silently used defaults.
  Missing settings are now copied in at startup.

## Phase 5b and later

- Player profile, crates, reports and punishment GUIs, scoreboard/tab, SQLite storage,
  moving auth/TPA/staff messages into messages.yml, replacing the GUIAdminTools code.

## Essentials replacement and moderation
- Homes (`/home`, `/homes`, `/sethome`, `/delhome`, limits by permission tier, menu), `/spawn` and `/setspawn`
  (first join and respawn), `/back` (last teleport or death), shared warmup that cancels on move or damage.
- `/vanish` (hidden from players, seen by staff, stays on after rejoin, no item pickup or pressure plates).
- `/tempban` and `/tempmute`; bans, mutes, kicks and unbans go to `/history`; muted players can't use `/msg`
  and similar commands; staff with `adminpanel.moderation.exempt` can't be punished by other players.
- `/staffchat <message>` sends one message; helpers can use staff chat with `adminpanel.staffchat`.
- Every feature can be turned off in `modules:` (config.yml) or in `/panel` > Server Features. A turned-off
  command goes to another plugin with that command, or to vanilla.
- Server Features page also has set spawn, vanish, staff chat, and lists of banned and muted players.
- Fixed: staff mode left you in spectator after logging out; helpers with `adminpanel.tools.kick` couldn't
  `/kick`; `/kick` gave no message for a missing or offline player.
