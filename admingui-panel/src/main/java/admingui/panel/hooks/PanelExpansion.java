package admingui.panel.hooks;

import admingui.panel.teams.Team;
import admingui.panel.teams.TeamManager;
import admingui.panel.text.Text;
import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.OfflinePlayer;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * PlaceholderAPI placeholders, e.g. for scoreboards, tab lists and other plugins' chat formats:
 * {@code %adminpanel_team_name%}, {@code %adminpanel_team_tag%} (colored), {@code %adminpanel_team_tag_raw%},
 * {@code %adminpanel_team_role%}, {@code %adminpanel_team_level%}, {@code %adminpanel_team_members%},
 * {@code %adminpanel_team_online%}, {@code %adminpanel_team_kills%}, {@code %adminpanel_team_bank%}.
 * Only loaded when PlaceholderAPI is installed.
 */
public final class PanelExpansion extends PlaceholderExpansion {
   private final JavaPlugin plugin;

   private PanelExpansion(JavaPlugin plugin) {
      this.plugin = plugin;
   }

   /** Only call after checking PlaceholderAPI is enabled: this class can't even load without it. */
   public static void register(JavaPlugin plugin) {
      new PanelExpansion(plugin).register();
      plugin.getLogger().info("Registered PlaceholderAPI placeholders (%adminpanel_...%).");
   }

   @Override
   public String getIdentifier() {
      return "adminpanel";
   }

   @Override
   public String getAuthor() {
      return "Emberforge";
   }

   @Override
   public String getVersion() {
      return this.plugin.getPluginMeta().getVersion();
   }

   @Override
   public boolean persist() {
      return true;
   }

   @Override
   public String onRequest(OfflinePlayer player, String params) {
      TeamManager teams = TeamManager.get();
      if (player == null || teams == null || !params.startsWith("team_")) {
         return null;
      }
      Team team = teams.teamOf(player.getUniqueId());
      String key = params.substring("team_".length());
      if (team == null) {
         return key.equals("has") ? "false" : "";
      }
      return switch (key) {
         case "has" -> "true";
         case "name" -> team.name();
         case "tag" -> LegacyComponentSerializer.legacySection().serialize(Text.parse(teams.tagMini(team)));
         case "tag_raw" -> team.tag();
         case "color" -> team.color();
         case "role" -> team.role(player.getUniqueId()).key();
         case "level" -> String.valueOf(teams.level(team));
         case "xp" -> String.valueOf(team.xp());
         case "members" -> String.valueOf(team.members().size());
         case "max_members" -> String.valueOf(teams.maxMembers(team));
         case "online" -> String.valueOf(teams.onlineMembers(team).size());
         case "kills" -> String.valueOf(team.kills());
         case "deaths" -> String.valueOf(team.deaths());
         case "bank" -> VaultHook.format(team.bank());
         case "owner" -> team.owner() == null ? "" : TeamManager.nameOf(team.owner());
         default -> null;
      };
   }
}
