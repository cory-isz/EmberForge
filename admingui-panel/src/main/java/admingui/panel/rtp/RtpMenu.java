package admingui.panel.rtp;

import admingui.panel.gui.Gui;
import admingui.panel.gui.ItemBuilder;
import admingui.panel.gui.Menu;
import admingui.panel.hooks.VaultHook;
import admingui.panel.teams.TeamManager;
import admingui.panel.text.Messages;
import admingui.panel.text.Text;
import org.bukkit.Material;
import org.bukkit.entity.Player;

/** The /rtp menu, laid out by rtp.yml. Clicking a destination starts the teleport (with the team if toggled). */
final class RtpMenu extends Menu {
   private final RtpService rtp;
   private boolean withTeam;

   RtpMenu(Player viewer, RtpService rtp) {
      super(viewer, rtp.settings().menuRows, Text.parse(viewer, rtp.settings().menuTitle));
      this.rtp = rtp;
   }

   @Override
   protected void render() {
      RtpSettings settings = this.rtp.settings();
      long cooldown = this.rtp.cooldownLeft(this.viewer);

      for (RtpDestination destination : settings.destinations.values()) {
         if (destination.slot() < 0) {
            continue;
         }
         boolean allowed = this.rtp.canUse(this.viewer, destination);
         boolean loaded = destination.bukkitWorld() != null;
         double cost = this.rtp.costFor(this.viewer, destination) * (this.withTeam ? Math.max(1, this.teamSize()) : 1);
         String status;
         if (!loaded) {
            status = Messages.raw("rtp.menu.status-unavailable");
         } else if (!allowed) {
            status = Messages.raw("rtp.menu.status-locked");
         } else if (cooldown > 0L) {
            status = Messages.raw("rtp.menu.status-cooldown").replace("<time>", String.valueOf(cooldown));
         } else {
            status = Messages.raw("rtp.menu.status-ready");
         }

         int[] ring = loaded ? this.rtp.ring(destination.bukkitWorld(), destination) : new int[]{destination.minRadius(), destination.maxRadius()};
         ItemBuilder icon = ItemBuilder.of(destination.icon(), Material.GRASS_BLOCK)
            .viewer(this.viewer)
            .name(destination.name())
            .lore(destination.lore(), "min", String.valueOf(ring[0]), "max", String.valueOf(ring[1]))
            .lore("");
         if (cost > 0.0) {
            icon.lore(Messages.raw("rtp.menu.cost"), "cost", VaultHook.format(cost));
         }
         this.set(destination.slot(), icon.lore(status).glow(allowed && loaded && cooldown == 0L).build(), click -> {
            if (allowed && loaded) {
               this.close();
               this.rtp.start(this.viewer, destination.id(), this.withTeam);
            }
         });
      }

      if (settings.teamEnabled && settings.teamSlot >= 0 && TeamManager.get() != null && TeamManager.get().teamOf(this.viewer.getUniqueId()) != null) {
         this.set(settings.teamSlot, ItemBuilder.of(this.withTeam ? Material.LIME_BANNER : Material.WHITE_BANNER)
            .name(Messages.raw("rtp.menu.team-name"))
            .lore(Messages.rawList("rtp.menu.team-lore"), "!state", Messages.raw(this.withTeam ? "rtp.menu.team-on" : "rtp.menu.team-off"),
               "radius", String.valueOf(settings.teamRadius), "count", String.valueOf(this.teamSize()))
            .glow(this.withTeam)
            .build(), click -> {
            this.withTeam = !this.withTeam;
            this.refresh();
         });
      }

      // bottom-left, so it doesn't cover the team toggle (menu.team-slot, bottom-centre by default)
      this.set(this.size() - 9, ItemBuilder.of(Material.CLOCK)
         .name(Messages.raw("rtp.menu.cooldown-name"))
         .lore(cooldown > 0L ? Messages.raw("rtp.menu.status-cooldown").replace("<time>", String.valueOf(cooldown)) : Messages.raw("rtp.menu.status-ready"))
         .build());
      this.set(this.size() - 1, Gui.close(), click -> this.close());
      if (!settings.menuFiller.equalsIgnoreCase("none")) {
         this.fillEmpty(ItemBuilder.of(settings.menuFiller, Material.GRAY_STAINED_GLASS_PANE).name(" ").build());
      }
   }

   /** Team members (including the viewer) close enough to come along. */
   private int teamSize() {
      TeamManager teams = TeamManager.get();
      if (teams == null || teams.teamOf(this.viewer.getUniqueId()) == null) {
         return 1;
      }
      double radiusSquared = (double)this.rtp.settings().teamRadius * this.rtp.settings().teamRadius;
      return (int)teams.onlineMembers(teams.teamOf(this.viewer.getUniqueId())).stream()
         .filter(member -> member.getWorld() == this.viewer.getWorld() && member.getLocation().distanceSquared(this.viewer.getLocation()) <= radiusSquared)
         .filter(member -> member == this.viewer || admingui.panel.settings.PlayerSettings.joinsTeamRtp(member.getUniqueId()))
         .count();
   }
}
