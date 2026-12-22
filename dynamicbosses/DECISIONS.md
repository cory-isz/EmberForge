# Decisions

- **Location:** module `dynamicbosses` in the EmberForge repo, next to the other Paper plugins.
- **BetterModel 3.8.0:** newest stable release; its listing covers 1.21.4 – 26.3, so one version serves the whole range. It needs Java 25.
- **Compiler:** JDK 25 with `--release 21`. BetterModel's API is Java 25 bytecode, which JDK 21 can't read; our own jar stays Java 21.
- **Models:** the site needs a sign-in, so the owner supplied the files. They are bundled unmodified in the jar.
- **The body is never saved to disk.** The boss lives in `data.yml`; its mob is remade from there while the chunk is loaded. A crash can lose up to 5 s of health changes, but can't leave a duplicate or orphan. Stray tagged mobs are also removed when chunks load.
- **Vanilla bodies:** iron golem, zombified piglin with a golden axe, polar bear, all scaled up. Their own AI is removed, so both versions of the fight are identical. The model uses the same hitbox.
- **Players who decline the pack** are shown the vanilla mob, since the model would be broken textures for them.
- **Protected areas work both ways:** a player inside a region or claim can't be hurt and can't hurt the boss. Otherwise the border would be a free sniping spot.
- **"Return it" teleports** the boss home, because walking could fail. It only chases players who are within the leash of its spawn.
- **Environment damage** (falling, drowning, walls, other mobs) is ignored. Fire and lava count.
- **`/bosses spawn <boss>`** spawns at you; add `natural` for the full biome search. The console uses `natural` or coordinates.
- **`/bosses kill` gives no loot.** It is an admin removal.
- **Peaceful worlds** never get a boss, since players can't be hurt there.
- **Exact damage:** the difficulty multiplier is undone, so config numbers are what an unarmoured player takes. Armour and shields still work.
- **The 6 hour timer** restarts whenever a boss appears, and is saved across restarts.
- **`setRemoveWhenFarAway`** is deprecated in 26.3 but still present; its replacement doesn't exist in 1.21.11.
