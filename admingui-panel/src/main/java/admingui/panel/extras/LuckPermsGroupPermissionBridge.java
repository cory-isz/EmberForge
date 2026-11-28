package admingui.panel.extras;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.permissions.PermissionAttachment;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

public final class LuckPermsGroupPermissionBridge implements Listener {
   private static final Set<String> BRIDGED_GROUPS = Collections.unmodifiableSet(
      new HashSet<>(Arrays.asList("owner", "ceo", "coowner", "dev", "developer", "admin", "mod", "moderator", "helper", "trainee"))
   );
   private final JavaPlugin plugin;
   private final Map<UUID, PermissionAttachment> attachments = new HashMap<>();
   private final Map<UUID, Set<String>> currentNodes = new HashMap<>();
   private BukkitTask task;

   public LuckPermsGroupPermissionBridge(JavaPlugin var1) {
      this.plugin = var1;
   }

   public void start() {
      this.task = this.plugin.getServer().getScheduler().runTaskTimer(this.plugin, this::syncOnline, 1L, 20L);
   }

   public void shutdown() {
      if (this.task != null) {
         this.task.cancel();
      }

      for (PermissionAttachment var2 : new ArrayList<>(this.attachments.values())) {
         try {
            var2.remove();
         } catch (RuntimeException var4) {
         }
      }

      this.attachments.clear();
      this.currentNodes.clear();
   }

   private void syncOnline() {
      for (Player var2 : this.plugin.getServer().getOnlinePlayers()) {
         this.sync(var2);
      }
   }

   private void sync(Player var1) {
      Set<String> var2 = this.readStaffPermissionNodes(var1);
      if (var2 != null) {
         UUID var3 = var1.getUniqueId();
         if (!var2.equals(this.currentNodes.get(var3))) {
            PermissionAttachment var4 = this.attachments.get(var3);
            if (var4 != null) {
               for (String var6 : new ArrayList<>(var4.getPermissions().keySet())) {
                  var4.unsetPermission(var6);
               }
            }

            if (var2.isEmpty()) {
               this.currentNodes.put(var3, Collections.emptySet());
               if (var4 != null) {
                  var4.remove();
                  this.attachments.remove(var3);
               }
            } else {
               if (var4 == null) {
                  var4 = var1.addAttachment(this.plugin);
                  this.attachments.put(var3, var4);
               }

               for (String var8 : var2) {
                  var4.setPermission(var8, true);
               }

               this.currentNodes.put(var3, var2);
            }
         }
      }
   }

   private Set<String> readStaffPermissionNodes(Player var1) {
      try {
         Class var2 = Class.forName("net.luckperms.api.LuckPermsProvider");
         Object var3 = var2.getMethod("get").invoke(null);
         Class var4 = Class.forName("net.luckperms.api.LuckPerms");
         Object var5 = var4.getMethod("getUserManager").invoke(var3);
         Class var6 = Class.forName("net.luckperms.api.model.user.UserManager");
         Object var7 = var6.getMethod("getUser", UUID.class).invoke(var5, var1.getUniqueId());
         if (var7 == null) {
            return null;
         } else {
            LinkedHashSet<String> var8 = new LinkedHashSet<>();
            Class var9 = Class.forName("net.luckperms.api.model.user.User");
            Object var10 = var9.getMethod("getPrimaryGroup").invoke(var7);
            if (var10 != null) {
               var8.add(var10.toString().toLowerCase(Locale.ROOT));
            }

            try {
               Method var11 = var4.getMethod("getContextManager");
               Object var12 = var11.invoke(var3);
               Class var13 = var11.getReturnType();
               Object var14 = null;

               for (Method var18 : var13.getMethods()) {
                  if (var18.getName().equals("getQueryOptions") && var18.getParameterCount() == 1) {
                     Class var19 = var18.getParameterTypes()[0];
                     if (var19.isInstance(var7)) {
                        var14 = var18.invoke(var12, var7);
                        break;
                     }

                     if (var19.isInstance(var1)) {
                        var14 = var18.invoke(var12, var1);
                     }
                  }
               }

               if (var14 != null) {
                  for (Method var35 : var9.getMethods()) {
                     if (var35.getName().equals("getInheritedGroups") && var35.getParameterCount() == 1 && var35.getParameterTypes()[0].isInstance(var14)) {
                        Object var36 = var35.invoke(var7, var14);
                        if (var36 instanceof Collection) {
                           Class var20 = Class.forName("net.luckperms.api.model.group.Group");
                           Method var21 = var20.getMethod("getName");

                           for (Object var23 : (Collection)var36) {
                              Object var24 = var21.invoke(var23);
                              if (var24 != null) {
                                 var8.add(var24.toString().toLowerCase(Locale.ROOT));
                              }
                           }
                        }
                        break;
                     }
                  }
               }
            } catch (LinkageError | ReflectiveOperationException var25) {
            }

            LinkedHashSet<String> var28 = new LinkedHashSet<>();

            for (String var30 : var8) {
               String var31 = var30.equals("co-owner") ? "coowner" : var30;
               if (BRIDGED_GROUPS.contains(var31)) {
                  var28.add("group." + var31);
               }
            }

            return var28;
         }
      } catch (ClassNotFoundException var26) {
         return null;
      } catch (LinkageError | ReflectiveOperationException var27) {
         this.plugin.getLogger().fine("LuckPerms permission bridge could not resolve " + var1.getName() + ": " + var27.getClass().getSimpleName());
         return null;
      }
   }

   @EventHandler
   public void onQuit(PlayerQuitEvent var1) {
      UUID var2 = var1.getPlayer().getUniqueId();
      this.currentNodes.remove(var2);
      PermissionAttachment var3 = this.attachments.remove(var2);
      if (var3 != null) {
         try {
            var3.remove();
         } catch (RuntimeException var5) {
         }
      }
   }
}
