package admingui.panel.extras;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.regex.Pattern;
import net.luckperms.api.LuckPerms;
import net.luckperms.api.LuckPermsProvider;
import net.luckperms.api.model.group.Group;
import net.luckperms.api.model.user.User;
import net.luckperms.api.model.user.UserManager;
import net.luckperms.api.node.NodeType;
import net.luckperms.api.node.types.InheritanceNode;
import net.luckperms.api.node.types.PrefixNode;
import org.bukkit.Bukkit;

/**
 * The only class that touches the LuckPerms API. RankManager calls it only after {@link #available()} is true, so
 * servers without LuckPerms never load these classes.
 *
 * A rank change removes the player's other managed groups (the ones in ranks.hierarchy), adds the new group, and
 * replaces the prefix AdminGUIPanel set before. Every other group, permission and meta value is left alone.
 */
final class LuckPermsRanks {
   /** Prefixes the old console-command version set, e.g. "&4&l[OWNER] " (always with a trailing space). */
   private static final Pattern LEGACY_PREFIX = Pattern.compile("^(?:&[0-9a-fk-or])+\\[[A-Z-]+\\] $");
   /** Priorities the old console-command version used for those prefixes. */
   private static final Set<Integer> LEGACY_PRIORITIES = Set.of(1000, 950, 900, 850, 800, 750, 700, 650, 600, 500, 450, 400, 350, 300, 250, 100, 1);

   enum Outcome {
      SAVED, MISSING_GROUP, FAILED
   }

   record Result(Outcome outcome, String detail) {
   }

   /** What to write: the group, and the prefix to set (null to leave prefixes alone). */
   record Change(String group, List<String> managedGroups, String prefix, int prefixPriority, Set<String> managedPrefixes) {
   }

   private LuckPermsRanks() {
   }

   static boolean available() {
      return Bukkit.getPluginManager().isPluginEnabled("LuckPerms");
   }

   private static LuckPerms api() {
      return LuckPermsProvider.get();
   }

   /** Highest managed group a loaded (online) user has, or null if the user isn't loaded or has none. */
   static String loadedRank(UUID player, List<String> hierarchy) {
      User user = api().getUserManager().getUser(player);
      return user == null ? null : highest(user, hierarchy);
   }

   /** Same, loading the user from storage first (works for offline players). Completes off the main thread. */
   static CompletableFuture<String> loadRank(UUID player, List<String> hierarchy) {
      return api().getUserManager().loadUser(player).thenApply(user -> highest(user, hierarchy));
   }

   private static String highest(User user, List<String> hierarchy) {
      String best = null;
      int bestIndex = Integer.MAX_VALUE;
      for (InheritanceNode node : user.getNodes(NodeType.INHERITANCE)) {
         int index = hierarchy.indexOf(node.getGroupName());
         if (index >= 0 && index < bestIndex) {
            best = node.getGroupName();
            bestIndex = index;
         }
      }
      return best;
   }

   /**
    * Applies a rank change and saves it. Completes off the main thread. On a failure after the user was edited, the
    * user is reloaded from storage so the half-made change doesn't stay in memory.
    */
   static CompletableFuture<Result> assign(UUID player, Change change) {
      LuckPerms api = api();
      UserManager users = api.getUserManager();
      return api.getGroupManager().loadGroup(change.group()).thenCompose((Optional<Group> group) -> {
         if (group.isEmpty()) {
            return CompletableFuture.completedFuture(new Result(Outcome.MISSING_GROUP, change.group()));
         }
         return users.loadUser(player).thenCompose(user -> {
            edit(user, change);
            return users.saveUser(user).thenApply(saved -> {
               api.getMessagingService().ifPresent(messaging -> messaging.pushUserUpdate(user));
               return new Result(Outcome.SAVED, null);
            });
         });
      }).exceptionally(error -> {
         if (users.isLoaded(player)) {
            users.loadUser(player); // throw away the unsaved in-memory edit
         }
         Throwable cause = error.getCause() != null ? error.getCause() : error;
         return new Result(Outcome.FAILED, cause.getClass().getSimpleName() + ": " + cause.getMessage());
      });
   }

   private static void edit(User user, Change change) {
      // only the groups from ranks.hierarchy; unrelated groups stay
      user.data().clear(NodeType.INHERITANCE.predicate(node -> change.managedGroups().contains(node.getGroupName())));
      user.data().add(InheritanceNode.builder(change.group()).build());
      if (change.prefix() == null) {
         return;
      }
      // only prefixes AdminGUIPanel set (a configured display value, or the old version's format); others stay
      user.data().clear(NodeType.PREFIX.predicate(node -> isManagedPrefix(node, change.managedPrefixes())));
      user.data().add(PrefixNode.builder(change.prefix(), change.prefixPriority()).build());
   }

   private static boolean isManagedPrefix(PrefixNode node, Set<String> managed) {
      String value = node.getMetaValue();
      return managed.contains(value) || LEGACY_PRIORITIES.contains(node.getPriority()) && LEGACY_PREFIX.matcher(value).matches();
   }
}
