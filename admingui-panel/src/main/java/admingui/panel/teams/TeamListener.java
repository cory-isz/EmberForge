package admingui.panel.teams;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.Tameable;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;

/** Team chat, team tags in chat, friendly fire, XP from kills, chest saving and home warmups. */
public final class TeamListener implements Listener {
   private final TeamManager teams;
   /** killer -> victim -> last time that kill gave XP, so two friends can't farm each other */
   private final Map<UUID, Map<UUID, Long>> recentKills = new HashMap<>();

   public TeamListener(TeamManager teams) {
      this.teams = teams;
   }

   // ---------------------------------------------------------------- chat

   /** Routes chat to team/ally chat when the player toggled it on. Runs first so nothing else sees the message. */
   @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
   public void onChatRoute(AsyncPlayerChatEvent event) {
      Player player = event.getPlayer();
      TeamManager.ChatMode mode = this.teams.chatMode(player.getUniqueId());
      String message = event.getMessage();
      boolean ally = mode == TeamManager.ChatMode.ALLY;
      boolean team = mode == TeamManager.ChatMode.TEAM;

      // Quick prefixes work without toggling: "!hello" goes to team chat (configurable).
      String quick = this.teams.config().getString("teams.quick-chat-prefix", "!");
      if (mode == TeamManager.ChatMode.PUBLIC && quick != null && !quick.isEmpty() && message.startsWith(quick) && message.length() > quick.length()) {
         if (this.teams.teamOf(player.getUniqueId()) != null) {
            team = true;
            message = message.substring(quick.length()).trim();
         }
      }

      if (!team && !ally) {
         return;
      }
      event.setCancelled(true);
      String text = message;
      boolean toAllies = ally;
      Bukkit.getScheduler().runTask(this.teams.plugin(), () -> this.teams.chat(player, text, toAllies));
   }

   /** Puts the team tag in front of public chat, after the rank and name color plugins have built the format. */
   @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
   public void onChatTag(AsyncPlayerChatEvent event) {
      if (!this.teams.config().getBoolean("teams.chat-tag", true)) {
         return;
      }
      Team team = this.teams.teamOf(event.getPlayer().getUniqueId());
      if (team != null) {
         // Tags are letters/digits only, so they can't contain % and break the format string.
         event.setFormat(this.teams.tagLegacy(team) + " §r" + event.getFormat());
      }
   }

   // ---------------------------------------------------------------- combat

   @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
   public void onDamage(EntityDamageByEntityEvent event) {
      if (!(event.getEntity() instanceof Player victim)) {
         return;
      }
      Player attacker = attacker(event.getDamager());
      if (attacker == null || attacker.equals(victim)) {
         return;
      }

      Team attackerTeam = this.teams.teamOf(attacker.getUniqueId());
      Team victimTeam = this.teams.teamOf(victim.getUniqueId());
      if (attackerTeam == null || victimTeam == null) {
         return;
      }
      boolean sameTeam = attackerTeam == victimTeam && !attackerTeam.friendlyFire();
      boolean allies = this.teams.allied(attackerTeam, victimTeam) && !this.teams.config().getBoolean("teams.ally-damage", false);
      if (sameTeam || allies) {
         event.setCancelled(true);
      }
   }

   private static Player attacker(Entity damager) {
      if (damager instanceof Player player) {
         return player;
      }
      if (damager instanceof Projectile projectile && projectile.getShooter() instanceof Player shooter) {
         return shooter;
      }
      if (damager instanceof Tameable pet && pet.getOwner() instanceof Player owner) {
         return owner;
      }
      return null;
   }

   @EventHandler(priority = EventPriority.MONITOR)
   public void onPlayerDeath(PlayerDeathEvent event) {
      Player victim = event.getEntity();
      Player killer = victim.getKiller();
      Team victimTeam = this.teams.teamOf(victim.getUniqueId());
      Team killerTeam = killer == null ? null : this.teams.teamOf(killer.getUniqueId());
      if (killer == null || killer.equals(victim) || killerTeam != null && killerTeam == victimTeam) {
         return;
      }

      this.teams.recordKill(killerTeam, victimTeam);
      if (killerTeam == null || !this.freshKill(killer.getUniqueId(), victim.getUniqueId())) {
         return;
      }
      long xp = this.teams.config().getLong("teams.xp.player-kill", 25L);
      if (victimTeam != null && killerTeam.enemies().contains(victimTeam.id())) {
         xp = Math.round(xp * this.teams.config().getDouble("teams.xp.enemy-multiplier", 2.0));
      }
      this.teams.addXp(killerTeam, xp);
   }

   /** False if this killer already got XP for this victim within the cooldown. */
   private boolean freshKill(UUID killer, UUID victim) {
      long cooldown = this.teams.config().getLong("teams.xp.same-victim-cooldown-seconds", 600L) * 1000L;
      long now = System.currentTimeMillis();
      Map<UUID, Long> victims = this.recentKills.computeIfAbsent(killer, id -> new HashMap<>());
      victims.values().removeIf(time -> now - time > cooldown);
      if (victims.containsKey(victim)) {
         return false;
      }
      victims.put(victim, now);
      return true;
   }

   @EventHandler(priority = EventPriority.MONITOR)
   public void onMobDeath(EntityDeathEvent event) {
      if (!(event.getEntity() instanceof Enemy) || event.getEntity() instanceof Player) {
         return;
      }
      Player killer = event.getEntity().getKiller();
      Team team = killer == null ? null : this.teams.teamOf(killer.getUniqueId());
      long xp = this.teams.config().getLong("teams.xp.mob-kill", 1L);
      if (team != null && xp > 0L) {
         this.teams.addXp(team, xp);
      }
   }

   // ---------------------------------------------------------------- chest and warmups

   @EventHandler
   public void onChestClose(InventoryCloseEvent event) {
      if (event.getInventory().getHolder() instanceof TeamManager.ChestHolder) {
         this.teams.save();
      }
   }

   @EventHandler(ignoreCancelled = true)
   public void onMove(PlayerMoveEvent event) {
      TeamManager.Warmup warmup = this.teams.warmup(event.getPlayer().getUniqueId());
      if (warmup == null) {
         return;
      }
      Location from = warmup.start();
      Location to = event.getTo();
      if (to.getWorld() != from.getWorld() || to.getBlockX() != from.getBlockX() || to.getBlockY() != from.getBlockY() || to.getBlockZ() != from.getBlockZ()) {
         this.teams.cancelWarmup(event.getPlayer().getUniqueId(), "teams.home-cancelled-move");
      }
   }

   @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
   public void onHurt(EntityDamageEvent event) {
      if (event.getEntity() instanceof Player player && this.teams.warmup(player.getUniqueId()) != null) {
         this.teams.cancelWarmup(player.getUniqueId(), "teams.home-cancelled-damage");
      }
   }

   @EventHandler
   public void onQuit(PlayerQuitEvent event) {
      this.teams.cancelWarmup(event.getPlayer().getUniqueId(), null);
      this.recentKills.remove(event.getPlayer().getUniqueId());
   }
}
