package admingui.panel.rewards;

import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.logging.Logger;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;

/** One quest from quests.yml. */
public record Quest(String id, QuestType type, Set<String> targets, long amount, Material icon, String name, String description, Reward reward) {
   static Quest parse(String id, ConfigurationSection section, Logger logger) {
      return parse(id, section, logger, Reward.DEFAULT_KEY_COMMAND);
   }

   static Quest parse(String id, ConfigurationSection section, Logger logger, String keyCommand) {
      QuestType type = QuestType.parse(section.getString("type"));
      if (type == null) {
         logger.warning("quests.yml: quest '" + id + "' has an unknown type '" + section.getString("type") + "'");
         return null;
      }
      Set<String> targets = new HashSet<>();
      for (String target : section.getStringList("targets")) {
         targets.add(target.toLowerCase(Locale.ROOT).replace("minecraft:", ""));
      }
      Material icon = Material.matchMaterial(section.getString("icon", "BOOK"));
      return new Quest(id, type, Set.copyOf(targets), Math.max(1L, section.getLong("amount", 1L)), icon == null ? Material.BOOK : icon,
         section.getString("name", id), section.getString("description", ""),
         Reward.parse(section.getConfigurationSection("rewards"), logger, "quests.yml quest " + id, keyCommand));
   }

   /** Does doing something to {@code target} (a block/mob/item name) count for this quest? */
   boolean matches(String target) {
      return this.targets.isEmpty() || target != null && this.targets.contains(target.toLowerCase(Locale.ROOT));
   }
}
