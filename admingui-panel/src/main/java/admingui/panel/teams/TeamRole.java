package admingui.panel.teams;

import java.util.Locale;

/** Team ranks, highest first. Higher roles can manage lower ones. */
public enum TeamRole {
   OWNER,
   ADMIN,
   MOD,
   MEMBER,
   RECRUIT;

   /** True if this role ranks above {@code other}. */
   public boolean above(TeamRole other) {
      return this.ordinal() < other.ordinal();
   }

   public TeamRole promoted() {
      return this == OWNER || this == ADMIN ? this : values()[this.ordinal() - 1];
   }

   public TeamRole demoted() {
      return this == OWNER || this == RECRUIT ? this : values()[this.ordinal() + 1];
   }

   public String key() {
      return this.name().toLowerCase(Locale.ROOT);
   }

   public static TeamRole parse(String value, TeamRole fallback) {
      try {
         return valueOf(value.toUpperCase(Locale.ROOT));
      } catch (IllegalArgumentException | NullPointerException e) {
         return fallback;
      }
   }
}
