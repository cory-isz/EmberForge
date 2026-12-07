package emberforge.endReset;

import java.util.ArrayList;
import java.util.List;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.boss.DragonBattle;
import org.bukkit.boss.DragonBattle.RespawnPhase;
import org.bukkit.entity.EnderCrystal;
import org.bukkit.entity.EnderDragon;
import org.bukkit.entity.Entity;

public final class FightResetter {
    private FightResetter() {
    }

    public static List<String> reset(EndReset plugin) {
        List<String> out = new ArrayList<>();
        World end = plugin.getEndWorld();
        if (end == null) {
            out.add("&cNo End world found. Set 'end-world' in config.yml.");
            return out;
        }

        DragonBattle battle = end.getEnderDragonBattle();
        if (battle == null) {
            out.add("&cThat world has no dragon fight.");
            return out;
        }

        for (int cx = -4; cx <= 4; cx++) {
            for (int cz = -4; cz <= 4; cz++) {
                end.getChunkAt(cx, cz);
            }
        }

        Location portal = battle.getEndPortalLocation();
        if (portal != null) {
            for (int y = portal.getBlockY(); y <= portal.getBlockY() + 12; y++) {
                Block b = end.getBlockAt(portal.getBlockX(), y, portal.getBlockZ());
                if (b.getType() == Material.DRAGON_EGG) {
                    b.setType(Material.AIR, false);
                    out.add("&eRemoved the egg sitting on the exit portal.");
                }
            }
        }

        EnderDragon dragon = battle.getEnderDragon();
        if (dragon != null && !dragon.isDead()) {
            battle.setPreviouslyKilled(false);
            out.add("&aA dragon is already alive. Whoever kills it will now get a new dragon egg.");
            return out;
        }

        if (battle.getRespawnPhase() != RespawnPhase.NONE) {
            battle.setPreviouslyKilled(false);
            out.add("&aA respawn is already in progress. The next kill will drop a new egg.");
            return out;
        }

        if (portal == null) {
            battle.generateEndPortal(false);
            portal = battle.getEndPortalLocation();
            if (portal == null) {
                out.add("&cCouldn't find or build the exit portal. Try again with a player standing on the main island.");
                return out;
            }
        }

        battle.setPreviouslyKilled(true);
        List<EnderCrystal> crystals = new ArrayList<>();
        int[][] offsets = new int[][]{{3, 0}, {-3, 0}, {0, 3}, {0, -3}};

        for (int[] o : offsets) {
            Location at = portal.clone().add(o[0] + 0.5, 1.0, o[1] + 0.5);
            EnderCrystal crystal = (EnderCrystal)end.spawn(at, EnderCrystal.class, c -> c.setShowingBottom(false));
            crystals.add(crystal);
        }

        boolean started = battle.initiateRespawn(crystals);
        if (!started) {
            crystals.forEach(Entity::remove);
            battle.setPreviouslyKilled(false);
            out.add("&cThe server refused to start the respawn (the dragon fight hasn't been won yet on this world).");
            out.add("&eThe next dragon kill will still drop a new egg.");
            return out;
        }

        battle.setPreviouslyKilled(false);
        if (plugin.getConfig().getBoolean("fight.announce-respawn", true)) {
            org.bukkit.Bukkit.broadcast(plugin.prefixed("dragon-respawned"));
        }
        out.add("&aDragon respawn started! The pillars and crystals will rebuild and a new dragon will spawn.");
        out.add("&aWhen it dies it will drop a brand-new dragon egg.");
        if (end.getPlayers().isEmpty()) {
            out.add("&eNote: nobody is in the End, so the respawn animation will play when the first player arrives.");
        }

        return out;
    }

    public static List<String> status(EndReset plugin) {
        List<String> out = new ArrayList<>();
        World end = plugin.getEndWorld();
        if (end != null && end.getEnderDragonBattle() != null) {
            DragonBattle battle = end.getEnderDragonBattle();
            EnderDragon dragon = battle.getEnderDragon();
            out.add("&eEnd world: &f" + end.getName());
            out.add("&eDragon alive: &f" + (dragon != null && !dragon.isDead()));
            out.add("&eRespawn phase: &f" + battle.getRespawnPhase());
            out.add("&eNext kill drops an egg: &f" + (battle.hasBeenPreviouslyKilled() ? "no" : "yes"));
            if (dragon != null && !dragon.isDead()) {
                out.add("&eDragon health: &f" + Math.round(dragon.getHealth()) + " &7/ " + Math.round(dragon.getMaxHealth()));
            }
            out.add("&ePlayers in the End: &f" + end.getPlayers().size());
            return out;
        } else {
            out.add("&cNo End world / dragon fight found.");
            return out;
        }
    }
}
