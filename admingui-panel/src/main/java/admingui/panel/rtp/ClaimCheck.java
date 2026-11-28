package admingui.panel.rtp;

import admingui.panel.teams.Team;
import admingui.panel.teams.TeamManager;
import java.lang.reflect.Method;
import java.util.UUID;
import java.util.logging.Logger;
import org.bukkit.Bukkit;
import org.bukkit.Location;

/**
 * "Is this spot someone's land?" for WorldGuard regions, GriefPrevention claims and other teams' homes.
 * The plugins are reached by reflection, so neither is required. If a lookup ever throws, that hook is turned
 * off with a warning instead of breaking RTP.
 */
final class ClaimCheck {
   private final RtpSettings settings;
   private final Logger logger;
   private boolean worldGuardBroken;
   private boolean griefPreventionBroken;
   // WorldGuard: WorldGuard.getInstance().getPlatform().getRegionContainer().createQuery().getApplicableRegions(BukkitAdapter.adapt(loc)).size()
   private Object wgQuery;
   private Method wgAdapt;
   private Method wgApplicable;
   private Method wgSize;
   // GriefPrevention: GriefPrevention.instance.dataStore.getClaimAt(loc, true, null)
   private Object gpDataStore;
   private Method gpClaimAt;

   ClaimCheck(RtpSettings settings, Logger logger) {
      this.settings = settings;
      this.logger = logger;
   }

   /** True if {@code location} is protected land the player shouldn't be dropped into. {@code mover} may be null. */
   boolean claimed(Location location, UUID mover) {
      return this.worldGuard(location) || this.griefPrevention(location) || this.nearOtherTeamHome(location, mover);
   }

   private boolean worldGuard(Location location) {
      if (!this.settings.avoidWorldGuard || this.worldGuardBroken || !Bukkit.getPluginManager().isPluginEnabled("WorldGuard")) {
         return false;
      }
      try {
         if (this.wgQuery == null) {
            Class<?> worldGuard = Class.forName("com.sk89q.worldguard.WorldGuard");
            Object instance = worldGuard.getMethod("getInstance").invoke(null);
            Object platform = instance.getClass().getMethod("getPlatform").invoke(instance);
            Object container = platform.getClass().getMethod("getRegionContainer").invoke(platform);
            this.wgQuery = container.getClass().getMethod("createQuery").invoke(container);
            Class<?> adapter = Class.forName("com.sk89q.worldedit.bukkit.BukkitAdapter");
            this.wgAdapt = adapter.getMethod("adapt", Location.class);
            Class<?> weLocation = Class.forName("com.sk89q.worldedit.util.Location");
            this.wgApplicable = this.wgQuery.getClass().getMethod("getApplicableRegions", weLocation);
         }
         Object regions = this.wgApplicable.invoke(this.wgQuery, this.wgAdapt.invoke(null, location));
         if (this.wgSize == null) {
            this.wgSize = regions.getClass().getMethod("size");
         }
         return (int)this.wgSize.invoke(regions) > 0;
      } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
         this.worldGuardBroken = true;
         this.logger.warning("RTP: couldn't check WorldGuard regions (" + e + "). WorldGuard checks are off until restart.");
         return false;
      }
   }

   private boolean griefPrevention(Location location) {
      if (!this.settings.avoidGriefPrevention || this.griefPreventionBroken || !Bukkit.getPluginManager().isPluginEnabled("GriefPrevention")) {
         return false;
      }
      try {
         if (this.gpDataStore == null) {
            Class<?> main = Class.forName("me.ryanhamshire.GriefPrevention.GriefPrevention");
            Object instance = main.getField("instance").get(null);
            this.gpDataStore = main.getField("dataStore").get(instance);
            Class<?> claim = Class.forName("me.ryanhamshire.GriefPrevention.Claim");
            this.gpClaimAt = this.gpDataStore.getClass().getMethod("getClaimAt", Location.class, boolean.class, claim);
         }
         return this.gpClaimAt.invoke(this.gpDataStore, location, true, null) != null;
      } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
         this.griefPreventionBroken = true;
         this.logger.warning("RTP: couldn't check GriefPrevention claims (" + e + "). GriefPrevention checks are off until restart.");
         return false;
      }
   }

   private boolean nearOtherTeamHome(Location location, UUID mover) {
      TeamManager teams = TeamManager.get();
      int radius = this.settings.teamHomeRadius;
      if (teams == null || radius <= 0) {
         return false;
      }
      Team own = mover == null ? null : teams.teamOf(mover);
      double radiusSquared = (double)radius * radius;
      for (Team team : teams.all()) {
         Location home = team.home();
         if (team != own && home != null && home.getWorld() == location.getWorld() && horizontalDistanceSquared(home, location) <= radiusSquared) {
            return true;
         }
      }
      return false;
   }

   /** Distance ignoring height: a base protects the land around it whether it's on a mountain or in a cave. */
   private static double horizontalDistanceSquared(Location a, Location b) {
      double dx = a.getX() - b.getX();
      double dz = a.getZ() - b.getZ();
      return dx * dx + dz * dz;
   }
}
