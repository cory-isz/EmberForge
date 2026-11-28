package admingui.panel.text;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

/**
 * Turns config text into Adventure components.
 *
 * Accepts MiniMessage ({@code <gradient:gold:red>Hi</gradient>}, {@code <hover:show_text:'...'>}) and the
 * old {@code &a}/{@code &l}/{@code &#ff8800} codes, even mixed in one string, so existing configs keep working.
 * Placeholder values are inserted as plain text, so a player named {@code <red>} can't inject formatting.
 */
public final class Text {
   private static final MiniMessage MINI = MiniMessage.miniMessage();
   private static final Pattern HEX = Pattern.compile("[&§]#([0-9a-fA-F]{6})");
   private static final Pattern LEGACY = Pattern.compile("[&§]([0-9a-fk-orA-FK-OR])");
   private static final Pattern PLACEHOLDER_KEY = Pattern.compile("[a-z0-9_-]+");
   private static final Pattern SAFE_VALUE = Pattern.compile("[A-Za-z0-9_]+");
   private static Method papiSetPlaceholders;
   private static boolean papiChecked;

   private Text() {
   }

   /** Parses {@code input} with {@code placeholders} given as name/value pairs: {@code parse("<player> hi", "player", name)}. */
   public static Component parse(String input, String... placeholders) {
      return parse(null, input, placeholders);
   }

   /** Like {@link #parse(String, String...)}, also filling PlaceholderAPI placeholders for {@code viewer} when installed. */
   public static Component parse(Player viewer, String input, String... placeholders) {
      if (input == null || input.isEmpty()) {
         return Component.empty();
      }

      String text = viewer == null ? input : papi(viewer, input);
      return MINI.deserialize(inlineSafeValues(legacyToMini(text), placeholders), resolver(placeholders));
   }

   /** Parses text for item names and lore, which Minecraft otherwise shows in italics. */
   public static Component item(Player viewer, String input, String... placeholders) {
      return Component.empty().decoration(TextDecoration.ITALIC, false).append(parse(viewer, input, placeholders));
   }

   public static List<Component> itemLines(Player viewer, List<String> lines, String... placeholders) {
      List<Component> out = new ArrayList<>(lines.size());
      for (String line : lines) {
         out.add(item(viewer, line, placeholders));
      }
      return out;
   }

   /**
    * MiniMessage doesn't fill placeholders inside tag arguments, e.g. {@code <click:run_command:'/team join <team>'>}.
    * Values made only of letters, digits and _ (player and team names, numbers) can't carry formatting, so they're
    * safe to substitute as plain text everywhere, which makes them work inside click and hover arguments too.
    */
   private static String inlineSafeValues(String text, String... placeholders) {
      for (int i = 0; i + 1 < placeholders.length; i += 2) {
         String key = placeholders[i].toLowerCase();
         String value = placeholders[i + 1];
         if (!key.startsWith("!") && value != null && SAFE_VALUE.matcher(value).matches() && PLACEHOLDER_KEY.matcher(key).matches()) {
            text = text.replace("<" + key + ">", value);
         }
      }
      return text;
   }

   public static TagResolver resolver(String... placeholders) {
      if (placeholders.length % 2 != 0) {
         throw new IllegalArgumentException("Placeholders must be name/value pairs");
      }

      TagResolver.Builder builder = TagResolver.builder();
      for (int i = 0; i < placeholders.length; i += 2) {
         String key = placeholders[i].toLowerCase();
         String value = placeholders[i + 1] == null ? "" : placeholders[i + 1];
         // A leading ! marks a value the plugin built itself (like a colored team tag): its formatting is kept.
         // Never use it for text a player typed.
         boolean formatted = key.startsWith("!");
         if (formatted) {
            key = key.substring(1);
         }
         if (PLACEHOLDER_KEY.matcher(key).matches()) {
            builder.resolver(formatted ? Placeholder.parsed(key, value) : Placeholder.unparsed(key, value));
         }
      }
      return builder.build();
   }

   public static String[] pairs(Map<String, String> placeholders) {
      String[] out = new String[placeholders.size() * 2];
      int i = 0;
      for (Map.Entry<String, String> entry : placeholders.entrySet()) {
         out[i++] = entry.getKey();
         out[i++] = entry.getValue();
      }
      return out;
   }

   /**
    * Rewrites legacy codes as MiniMessage tags. A legacy color also cleared bold/italic/etc., so each color
    * becomes {@code <reset><color>} to keep old strings looking exactly the same.
    */
   public static String legacyToMini(String input) {
      if (input.indexOf('&') < 0 && input.indexOf('§') < 0) {
         return input;
      }

      String text = HEX.matcher(input).replaceAll("<reset><#$1>");
      Matcher matcher = LEGACY.matcher(text);
      StringBuilder out = new StringBuilder();
      while (matcher.find()) {
         matcher.appendReplacement(out, Matcher.quoteReplacement(tagFor(Character.toLowerCase(matcher.group(1).charAt(0)))));
      }
      matcher.appendTail(out);
      return out.toString();
   }

   private static String tagFor(char code) {
      return switch (code) {
         case '0' -> "<reset><black>";
         case '1' -> "<reset><dark_blue>";
         case '2' -> "<reset><dark_green>";
         case '3' -> "<reset><dark_aqua>";
         case '4' -> "<reset><dark_red>";
         case '5' -> "<reset><dark_purple>";
         case '6' -> "<reset><gold>";
         case '7' -> "<reset><gray>";
         case '8' -> "<reset><dark_gray>";
         case '9' -> "<reset><blue>";
         case 'a' -> "<reset><green>";
         case 'b' -> "<reset><aqua>";
         case 'c' -> "<reset><red>";
         case 'd' -> "<reset><light_purple>";
         case 'e' -> "<reset><yellow>";
         case 'f' -> "<reset><white>";
         case 'k' -> "<obfuscated>";
         case 'l' -> "<bold>";
         case 'm' -> "<strikethrough>";
         case 'n' -> "<underlined>";
         case 'o' -> "<italic>";
         default -> "<reset>";
      };
   }

   /** Fills PlaceholderAPI placeholders if PlaceholderAPI is installed; otherwise returns the text unchanged. */
   public static String papi(Player player, String text) {
      if (text.indexOf('%') < 0) {
         return text;
      }

      if (!papiChecked) {
         papiChecked = true;
         if (Bukkit.getPluginManager().isPluginEnabled("PlaceholderAPI")) {
            try {
               papiSetPlaceholders = Class.forName("me.clip.placeholderapi.PlaceholderAPI").getMethod("setPlaceholders", org.bukkit.OfflinePlayer.class, String.class);
            } catch (ReflectiveOperationException e) {
               papiSetPlaceholders = null;
            }
         }
      }

      if (papiSetPlaceholders == null) {
         return text;
      }

      try {
         return (String)papiSetPlaceholders.invoke(null, player, text);
      } catch (ReflectiveOperationException | RuntimeException e) {
         return text;
      }
   }
}
