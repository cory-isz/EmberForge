package emberforge.instantxp;

import java.util.concurrent.ThreadLocalRandom;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.entity.ExperienceOrb;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntitySpawnEvent;
import org.bukkit.plugin.java.JavaPlugin;

public final class InstantXP extends JavaPlugin implements Listener {
    private boolean mobKills;
    private boolean blockBreaking;
    private boolean otherXp;
    private boolean mending;
    private boolean sound;
    private double radius;

    public void onEnable() {
        this.saveDefaultConfig();
        this.mobKills = this.getConfig().getBoolean("mob-kills", true);
        this.blockBreaking = this.getConfig().getBoolean("block-breaking", true);
        this.otherXp = this.getConfig().getBoolean("other-xp", true);
        this.radius = Math.max(1.0, this.getConfig().getDouble("other-xp-radius", 16.0));
        this.mending = this.getConfig().getBoolean("apply-mending", true);
        this.sound = this.getConfig().getBoolean("sound", true);
        this.getServer().getPluginManager().registerEvents(this, this);
    }

    private boolean canReceive(Player p) {
        return p != null && p.isOnline() && !p.isDead() && p.getGameMode() != GameMode.SPECTATOR && p.hasPermission("instantxp.use");
    }

    private void give(Player p, int amount) {
        if (amount > 0) {
            p.giveExp(amount, this.mending);
            if (this.sound) {
                float pitch = 0.6F + ThreadLocalRandom.current().nextFloat() * 0.8F;
                p.playSound(p.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, SoundCategory.PLAYERS, 0.15F, pitch);
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDeath(EntityDeathEvent event) {
        if (this.mobKills && event.getDroppedExp() > 0) {
            Player killer = event.getEntity().getKiller();
            if (!(event.getEntity() instanceof Player)) {
                if (this.canReceive(killer)) {
                    this.give(killer, event.getDroppedExp());
                    event.setDroppedExp(0);
                }
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        if (this.blockBreaking && event.getExpToDrop() > 0 && this.canReceive(event.getPlayer())) {
            this.give(event.getPlayer(), event.getExpToDrop());
            event.setExpToDrop(0);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onOrbSpawn(EntitySpawnEvent event) {
        if (this.otherXp && event.getEntity() instanceof ExperienceOrb orb) {
            Location var11 = orb.getLocation();
            Player nearest = null;
            double best = this.radius * this.radius;

            for (Player p : var11.getWorld().getPlayers()) {
                if (this.canReceive(p)) {
                    double d = p.getLocation().distanceSquared(var11);
                    if (d <= best) {
                        best = d;
                        nearest = p;
                    }
                }
            }

            if (nearest != null) {
                this.give(nearest, orb.getExperience());
                event.setCancelled(true);
            }
        }
    }
}
