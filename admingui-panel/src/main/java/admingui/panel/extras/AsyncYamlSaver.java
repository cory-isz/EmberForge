package admingui.panel.extras;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import java.util.logging.Level;
import org.bukkit.Bukkit;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * Writes data files off the main thread.
 *
 * Callers may call {@link #save} as often as they like: all saves of the same file within one tick are
 * merged into a single serialization on the next tick, and the disk write happens on a background thread.
 * Writes go to a temp file first and are then moved into place, so a crash mid-write never leaves a
 * half-written data file behind.
 */
public final class AsyncYamlSaver {
   private static final Map<File, Pending> SCHEDULED = new ConcurrentHashMap<>();
   private static ExecutorService io;

   private AsyncYamlSaver() {
   }

   private record Pending(JavaPlugin plugin, Supplier<String> contents) {
   }

   /** Queues {@code file} to be rewritten with whatever {@code contents} returns on the next tick. */
   public static void save(JavaPlugin plugin, File file, Supplier<String> contents) {
      if (plugin == null || !plugin.isEnabled() || !Bukkit.isPrimaryThread()) {
         // Shutting down (or called off-thread): write before returning so nothing is lost. This still goes
         // through the writer thread, so it can't be overwritten by an older write that is still queued.
         SCHEDULED.remove(file);
         String data = contents.get();
         try {
            executor().submit(() -> writeNow(plugin, file, data)).get();
         } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
         } catch (ExecutionException e) {
            writeNow(plugin, file, data);
         }
         return;
      }

      // the newest contents win: a later save in the same tick replaces the queued one
      if (SCHEDULED.put(file, new Pending(plugin, contents)) == null) {
         Bukkit.getScheduler().runTask(plugin, () -> {
            Pending pending = SCHEDULED.remove(file);
            if (pending != null) {
               String data = pending.contents().get();
               executor().execute(() -> writeNow(pending.plugin(), file, data));
            }
         });
      }
   }

   /** Writes every queued file and waits for the background writer to finish. Call from onDisable. */
   public static synchronized void flushAll() {
      List<Map.Entry<File, Pending>> pending = new ArrayList<>(SCHEDULED.entrySet());
      SCHEDULED.clear();
      for (Map.Entry<File, Pending> entry : pending) {
         Pending job = entry.getValue();
         String data = job.contents().get();
         executor().execute(() -> writeNow(job.plugin(), entry.getKey(), data));
      }

      if (io != null) {
         io.shutdown();
         try {
            if (!io.awaitTermination(10L, TimeUnit.SECONDS)) {
               Bukkit.getLogger().warning("[AdminGUIPanel] Data writer did not finish within 10 seconds.");
            }
         } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
         }
         io = null;
      }
   }

   private static synchronized ExecutorService executor() {
      if (io == null || io.isShutdown()) {
         io = Executors.newSingleThreadExecutor(runnable -> {
            Thread thread = new Thread(runnable, "AdminGUIPanel-DataWriter");
            thread.setDaemon(false);
            return thread;
         });
      }
      return io;
   }

   private static void writeNow(JavaPlugin plugin, File file, String data) {
      Path target = file.toPath();
      Path temp = target.resolveSibling(file.getName() + ".tmp");
      try {
         Files.createDirectories(target.getParent());
         Files.writeString(temp, data, StandardCharsets.UTF_8);
         try {
            Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
         } catch (AtomicMoveNotSupportedException e) {
            Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
         }
      } catch (IOException e) {
         (plugin != null ? plugin.getLogger() : Bukkit.getLogger()).log(Level.WARNING, "Could not save " + file.getName(), e);
      }
   }
}
