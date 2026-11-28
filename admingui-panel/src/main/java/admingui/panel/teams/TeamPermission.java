package admingui.panel.teams;

import java.util.EnumSet;
import java.util.Locale;
import java.util.Set;
import org.bukkit.Material;

/** Things a team role can be allowed to do. The owner can always do everything. */
public enum TeamPermission {
   INVITE(Material.WRITABLE_BOOK, TeamRole.MOD),
   KICK(Material.IRON_BOOTS, TeamRole.MOD),
   PROMOTE(Material.GOLDEN_HELMET, TeamRole.ADMIN),
   SET_HOME(Material.RED_BED, TeamRole.ADMIN),
   USE_HOME(Material.ENDER_PEARL, TeamRole.RECRUIT),
   CHEST(Material.CHEST, TeamRole.MEMBER),
   DEPOSIT(Material.GOLD_NUGGET, TeamRole.RECRUIT),
   WITHDRAW(Material.GOLD_INGOT, TeamRole.ADMIN),
   UPGRADE(Material.EXPERIENCE_BOTTLE, TeamRole.ADMIN),
   RELATIONS(Material.WHITE_BANNER, TeamRole.ADMIN),
   SETTINGS(Material.COMPARATOR, TeamRole.ADMIN);

   private final Material icon;
   private final TeamRole defaultMinimum;

   TeamPermission(Material icon, TeamRole defaultMinimum) {
      this.icon = icon;
      this.defaultMinimum = defaultMinimum;
   }

   public Material icon() {
      return this.icon;
   }

   public String key() {
      return this.name().toLowerCase(Locale.ROOT).replace('_', '-');
   }

   /** What {@code role} gets in a brand-new team. */
   public static Set<TeamPermission> defaultsFor(TeamRole role) {
      Set<TeamPermission> out = EnumSet.noneOf(TeamPermission.class);
      for (TeamPermission permission : values()) {
         if (!permission.defaultMinimum.above(role)) {
            out.add(permission);
         }
      }
      return out;
   }

   public static TeamPermission parse(String value) {
      try {
         return valueOf(value.toUpperCase(Locale.ROOT).replace('-', '_'));
      } catch (IllegalArgumentException e) {
         return null;
      }
   }
}
