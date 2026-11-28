package admingui.panel.teams;

import java.util.List;
import java.util.Locale;
import org.bukkit.Material;
import org.bukkit.configuration.file.FileConfiguration;

/**
 * Upgrades bought with team bank money. Costs, effects and required team levels are set per level in
 * {@code teams.upgrades.<key>} in config.yml.
 */
public enum TeamUpgrade {
   /** Extra member slots per level. */
   MEMBERS(Material.PLAYER_HEAD),
   /** Extra chest rows per level (chest starts at {@code teams.chest-rows}, max 6 rows). */
   CHEST(Material.CHEST),
   /** Extra percent of team XP per level. */
   XP_BOOST(Material.EXPERIENCE_BOTTLE);

   private final Material icon;

   TeamUpgrade(Material icon) {
      this.icon = icon;
   }

   public Material icon() {
      return this.icon;
   }

   public String key() {
      return this.name().toLowerCase(Locale.ROOT).replace('_', '-');
   }

   public int maxLevel(FileConfiguration config) {
      return this.costs(config).size();
   }

   /** Bank cost of reaching {@code level} (1-based), or -1 if there is no such level. */
   public double cost(FileConfiguration config, int level) {
      List<Double> costs = this.costs(config);
      return level >= 1 && level <= costs.size() ? costs.get(level - 1) : -1.0;
   }

   /** Team level needed to buy {@code level} of this upgrade. */
   public int requiredTeamLevel(FileConfiguration config, int level) {
      List<Integer> levels = config.getIntegerList("teams.upgrades." + this.key() + ".team-level");
      return level >= 1 && level <= levels.size() ? levels.get(level - 1) : 1;
   }

   /** How much each level adds (member slots, chest rows or XP percent). */
   public int perLevel(FileConfiguration config) {
      return config.getInt("teams.upgrades." + this.key() + ".per-level", this == XP_BOOST ? 10 : this == CHEST ? 1 : 2);
   }

   private List<Double> costs(FileConfiguration config) {
      return config.getDoubleList("teams.upgrades." + this.key() + ".costs");
   }
}
