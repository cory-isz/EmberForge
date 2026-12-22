package emberforge.dynamicbosses;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.entity.AreaEffectCloud;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.TNTPrimed;
import org.bukkit.entity.Tameable;
import org.bukkit.event.Cancellable;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityCombustByEntityEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDamageEvent.DamageCause;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityMountEvent;
import org.bukkit.event.entity.EntityPortalEvent;
import org.bukkit.event.entity.EntityPotionEffectEvent;
import org.bukkit.event.entity.EntityRegainHealthEvent;
import org.bukkit.event.entity.EntityTransformEvent;
import org.bukkit.event.player.PlayerInteractAtEntityEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerResourcePackStatusEvent;
import org.bukkit.event.world.EntitiesLoadEvent;
import org.bukkit.potion.PotionEffectType;

import java.util.Set;
import java.util.UUID;

final class BossListener implements Listener {

    // By damage type, because the DamageCause of magma and campfires changed in 26.2
    private static final Set<String> FIRE = Set.of("in_fire", "on_fire", "lava", "hot_floor", "campfire");

    private final DynamicBosses plugin;

    BossListener(DynamicBosses plugin) {
        this.plugin = plugin;
    }

    private Boss bossOf(Entity e) {
        Boss b = plugin.manager().boss();
        return b != null && b.isBody(e) ? b : null;
    }

    static boolean isFire(EntityDamageEvent e) {
        return FIRE.contains(e.getDamageSource().getDamageType().getKey().getKey());
    }

    // ------------------------------------------------------------------ the boss gets hurt

    /** The player behind this damage: directly, or through an arrow, pet, TNT or potion. */
    private static UUID owner(Entity e) {
        for (int depth = 0; e != null && depth < 4; depth++) {
            if (e instanceof Player) return e.getUniqueId();
            if (e instanceof Projectile p) e = p.getShooter() instanceof Entity s ? s : null;
            else if (e instanceof TNTPrimed t) e = t.getSource();
            else if (e instanceof AreaEffectCloud c) e = c.getSource() instanceof Entity s ? s : null;
            else if (e instanceof Tameable t) return t.getOwnerUniqueId();
            else return null;
        }
        return null;
    }

    private static UUID attacker(Boss b, EntityDamageEvent e) {
        UUID id = owner(e.getDamageSource().getCausingEntity());
        if (id == null) id = owner(e.getDamageSource().getDirectEntity());
        if (id == null && e instanceof EntityDamageByEntityEvent by) id = owner(by.getDamager());
        if (id == null && isFire(e) && b.lastIgniter() != null) id = b.lastIgniter().getUniqueId();
        return id;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBossDamage(EntityDamageEvent e) {
        Boss b = bossOf(e.getEntity());
        if (b == null || e.getCause() == DamageCause.KILL) return;
        UUID by = attacker(b, e);
        if (by == null && !isFire(e)) { // falling, drowning, walls, other mobs
            e.setCancelled(true);
            return;
        }
        Player p = by == null ? null : Bukkit.getPlayer(by);
        if (p != null && plugin.settings().safeInside() && plugin.protection().isProtected(p.getLocation())) {
            e.setCancelled(true);
            p.sendActionBar(Component.text("You can't hurt the boss from a protected area.", NamedTextColor.RED));
            return;
        }
        Entity direct = e instanceof EntityDamageByEntityEvent d ? d.getDamager() : null;
        double m = b.def().fight().damageTaken(b, e, direct);
        if (m != 1) e.setDamage(e.getDamage() * m);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBossDamaged(EntityDamageEvent e) {
        Boss b = bossOf(e.getEntity());
        if (b == null || e.getFinalDamage() <= 0) return;
        UUID by = e.getCause() == DamageCause.KILL ? null : attacker(b, e);
        // Once per player: for an offline pet owner this reads a file
        String name = by == null ? "?" : b.damage().containsKey(by) ? b.nameOf(by) : Bukkit.getOfflinePlayer(by).getName();
        b.hurt(by, name == null ? "?" : name, e.getFinalDamage());
    }

    @EventHandler(ignoreCancelled = true)
    public void onIgnite(EntityCombustByEntityEvent e) {
        Boss b = bossOf(e.getEntity());
        if (b == null) return;
        UUID by = owner(e.getCombuster());
        b.ignitedBy(by == null ? null : Bukkit.getPlayer(by));
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDeath(EntityDeathEvent e) {
        Boss b = bossOf(e.getEntity());
        if (b == null) return;
        if (b.health() > 0 && b.healthIsCapped()) { // one hit bigger than the body's capped health
            e.setReviveHealth(Math.min(b.bodyHealth(), 1));
            e.setCancelled(true);
            return;
        }
        e.getDrops().clear();
        e.setDroppedExp(0);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDied(EntityDeathEvent e) {
        Boss b = bossOf(e.getEntity());
        if (b != null) plugin.manager().died(b);
    }

    // ------------------------------------------------------------------ the boss hurts someone

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent e) {
        Boss b = bossOf(e.getDamager());
        if (b == null) return;
        // Only our own attacks count. Setting it here also undoes the difficulty multiplier.
        if (b.pendingDamage() < 0) e.setCancelled(true);
        else e.setDamage(b.pendingDamage());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHitLanded(EntityDamageByEntityEvent e) {
        Boss b = bossOf(e.getDamager());
        if (b != null) b.hitLanded();
    }

    // ------------------------------------------------------------------ things that must not happen to it

    private void deny(Entity e, Cancellable event) {
        if (bossOf(e) != null) event.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onHeal(EntityRegainHealthEvent e) {
        deny(e.getEntity(), e);
    }

    @EventHandler(ignoreCancelled = true)
    public void onBlock(EntityChangeBlockEvent e) {
        deny(e.getEntity(), e);
    }

    @EventHandler(ignoreCancelled = true)
    public void onPortal(EntityPortalEvent e) {
        deny(e.getEntity(), e);
    }

    @EventHandler(ignoreCancelled = true)
    public void onTransform(EntityTransformEvent e) {
        deny(e.getEntity(), e);
    }

    @EventHandler(ignoreCancelled = true)
    public void onMount(EntityMountEvent e) {
        deny(e.getEntity(), e);
        deny(e.getMount(), e);
    }

    /** Leads, name tags, iron ingots on the golem. */
    @EventHandler(ignoreCancelled = true)
    public void onInteract(PlayerInteractEntityEvent e) {
        deny(e.getRightClicked(), e);
    }

    @EventHandler(ignoreCancelled = true)
    public void onInteractAt(PlayerInteractAtEntityEvent e) {
        deny(e.getRightClicked(), e);
    }

    @EventHandler(ignoreCancelled = true)
    public void onEffect(EntityPotionEffectEvent e) {
        Boss b = bossOf(e.getEntity());
        if (b != null && b.def().fight().ignoresCold() && e.getNewEffect() != null
            && e.getNewEffect().getType().equals(PotionEffectType.SLOWNESS)) e.setCancelled(true);
    }

    // ------------------------------------------------------------------ housekeeping

    @EventHandler
    public void onEntitiesLoad(EntitiesLoadEvent e) {
        plugin.manager().removeStrays(e.getEntities());
    }

    @EventHandler
    public void onPack(PlayerResourcePackStatusEvent e) {
        plugin.packs().update(e.getPlayer(), e.getStatus());
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        plugin.packs().update(e.getPlayer(), e.getPlayer().getResourcePackStatus());
        if (plugin.loot().waiting(e.getPlayer().getUniqueId()) > 0) {
            e.getPlayer().sendMessage(Component.text("You have boss loot waiting: /bosses claim", NamedTextColor.GOLD));
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        plugin.packs().forget(e.getPlayer());
        Boss b = plugin.manager().boss();
        if (b != null) b.forgetViewer(e.getPlayer());
    }
}
