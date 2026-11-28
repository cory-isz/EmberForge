package me.clip.placeholderapi.expansion;

import org.bukkit.OfflinePlayer;

/** Compile-time stand-in for PlaceholderAPI's PlaceholderExpansion. Not shipped in the jar. */
public abstract class PlaceholderExpansion {
   public abstract String getIdentifier();

   public abstract String getAuthor();

   public abstract String getVersion();

   public boolean persist() {
      return false;
   }

   public String onRequest(OfflinePlayer player, String params) {
      return null;
   }

   public boolean register() {
      return false;
   }
}
