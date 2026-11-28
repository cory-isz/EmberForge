package admingui.panel.rewards;

import java.util.Locale;

public enum QuestType {
   BREAK,
   PLACE,
   KILL_MOB,
   KILL_PLAYER,
   FISH,
   CRAFT,
   SMELT,
   EAT,
   BREED,
   ENCHANT,
   PLAYTIME,
   WALK;

   public static QuestType parse(String value) {
      try {
         return valueOf(value.toUpperCase(Locale.ROOT).replace('-', '_'));
      } catch (IllegalArgumentException | NullPointerException e) {
         return null;
      }
   }
}
