package emberforge.ingamepanel;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * Files coming in from staff PCs. Pieces are written to a temp file on a background thread, and the
 * file only appears under its real name once all of it has arrived. All methods run on the main thread.
 */
final class Uploads {
    /** A mod that ignores the window is cut off, so it can't fill the server's memory. */
    private static final int MAX_WAITING = Proto.CHUNK * Proto.UPLOAD_WINDOW * 4;
    private static final int MAX_MASK_CHECK = 4 * 1024 * 1024;

    static final class Job {
        final UUID owner;
        final int id;
        final String folder, name;
        final int total;
        final boolean replace;
        final Path tmp;
        int received;              // main thread
        volatile int stored;       // written by the background thread
        volatile boolean dead;     // cancelled or failed: ignore whatever is still queued
        OutputStream out;          // background thread

        Job(UUID owner, int id, String folder, String name, int total, boolean replace, Path tmp) {
            this.owner = owner; this.id = id; this.folder = folder; this.name = name;
            this.total = total; this.replace = replace; this.tmp = tmp;
        }
    }

    private final IngamePanel plugin;
    private final Path tmpDir;
    private final Map<UUID, Job> jobs = new HashMap<>();
    private final ExecutorService disk = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "IngamePanel uploads");
        t.setDaemon(true);
        return t;
    });

    Uploads(IngamePanel plugin, Path tmpDir) {
        this.plugin = plugin;
        this.tmpDir = tmpDir;
        disk.execute(this::clearLeftovers);
    }

    /** Pieces left behind by a crash. */
    private void clearLeftovers() {
        if (!Files.isDirectory(tmpDir)) return;
        try (DirectoryStream<Path> ds = Files.newDirectoryStream(tmpDir, "*.part")) {
            for (Path p : ds) Files.deleteIfExists(p);
        } catch (IOException ignored) { }
    }

    void tell(Player p, int id, int state, int stored, String msg) {
        plugin.send(p, new Proto.Out(Proto.UPLOAD).i(id).i(state).i(stored).s(msg));
    }

    /** From the background thread. */
    private void tellLater(Job j, int state, String msg) {
        int stored = j.stored;
        onMain(() -> {
            Player p = Bukkit.getPlayer(j.owner);
            if (p != null) tell(p, j.id, state, stored, msg);
        });
    }

    private void onMain(Runnable r) {
        try {
            Bukkit.getScheduler().runTask(plugin, r);
        } catch (IllegalStateException | org.bukkit.plugin.IllegalPluginAccessException ignored) { } // shutting down
    }

    void begin(Player p, int id, String folder, String name, int total, boolean replace) {
        Job j = new Job(p.getUniqueId(), id, folder, name, total, replace, tmpDir.resolve(UUID.randomUUID() + ".part"));
        jobs.put(j.owner, j);
        disk.execute(() -> {
            if (j.dead) return;
            try {
                Files.createDirectories(tmpDir);
                long free = Files.getFileStore(tmpDir).getUsableSpace();
                if (free > 0 && free < total) throw new IOException("the server's disk is full");
                j.out = Files.newOutputStream(j.tmp);
                tellLater(j, Proto.UP_READY, "");
            } catch (IOException e) {
                fail(j, e);
            }
        });
    }

    void chunk(Player p, int id, byte[] data) {
        Job j = jobs.get(p.getUniqueId());
        if (j == null || j.id != id) return; // already cancelled
        if (j.dead) { jobs.remove(j.owner); return; }
        String no = null;
        if (!plugin.can(p, "ingamepanel.files.edit")) no = "You can't upload files.";
        else if (data.length > j.total - j.received) no = "Upload failed: the file came through the wrong size. Try again.";
        else if (j.received + data.length - j.stored > MAX_WAITING) no = "Upload failed: it came in faster than the server could save it.";
        if (no != null) {
            cancel(j.owner);
            tell(p, id, Proto.UP_FAILED, 0, no);
            return;
        }
        j.received += data.length;
        disk.execute(() -> {
            if (j.dead) return;
            try {
                j.out.write(data);
                j.stored += data.length;
                tellLater(j, Proto.UP_PROGRESS, "");
            } catch (IOException e) {
                fail(j, e);
            }
        });
    }

    /** The finished upload, or null (already answered) if it isn't complete. */
    Job take(Player p, int id) {
        Job j = jobs.get(p.getUniqueId());
        if (j == null || j.id != id) { tell(p, id, Proto.UP_FAILED, 0, "The upload was stopped. Try again."); return null; }
        jobs.remove(j.owner);
        if (j.dead) return null; // the failure was already sent
        if (j.received != j.total) {
            drop(j);
            tell(p, id, Proto.UP_FAILED, 0, "Upload failed: part of the file didn't arrive. Try again.");
            return null;
        }
        return j;
    }

    void finish(Player p, Job j, Path target, String shown) {
        String who = p.getName();
        disk.execute(() -> {
            if (j.dead) return;
            try {
                j.out.close();
                if (Files.size(j.tmp) != j.total) throw new IOException("part of the file is missing");
                if (hasMask(j.tmp)) {
                    drop(j);
                    tellLater(j, Proto.UP_FAILED, "Not uploaded: " + j.name + " says ***HIDDEN*** where a password or token goes. Put the real value in first.");
                    return;
                }
                if (j.replace && Files.exists(target)) IngamePanel.replaceFile(j.tmp, target);
                else Files.move(j.tmp, target); // refuses if the name was taken meanwhile
            } catch (IOException e) {
                fail(j, e);
                return;
            }
            boolean jar = FileNames.isJar(j.name);
            onMain(() -> plugin.getLogger().info(who + " (panel): uploaded " + shown + " (" + j.total + " bytes)"));
            tellLater(j, Proto.UP_DONE, "Uploaded " + j.name + "." + (jar ? " Restart to load it." : ""));
        });
    }

    /** Text copied out of the panel has hidden values; saving that would wipe the real password. */
    private static boolean hasMask(Path f) throws IOException {
        if (Files.size(f) > MAX_MASK_CHECK) return false;
        byte[] d = Files.readAllBytes(f);
        return !IngamePanel.looksBinary(d) && new String(d, StandardCharsets.ISO_8859_1).contains("***HIDDEN***");
    }

    private void fail(Job j, IOException e) {
        drop(j);
        String why = e instanceof FileAlreadyExistsException ? "that name was just taken"
                : e instanceof java.nio.file.AccessDeniedException ? "the server isn't allowed to write there"
                : e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
        tellLater(j, Proto.UP_FAILED, "Upload failed: " + why);
    }

    void cancel(UUID owner) {
        Job j = jobs.remove(owner);
        if (j != null) drop(j);
    }

    void cancel(UUID owner, int id) {
        Job j = jobs.get(owner);
        if (j != null && j.id == id) cancel(owner);
    }

    /** Throws the temp file away. Safe from either thread. */
    void drop(Job j) {
        j.dead = true;
        disk.execute(() -> {
            try {
                if (j.out != null) j.out.close();
            } catch (IOException ignored) { }
            try {
                Files.deleteIfExists(j.tmp);
            } catch (IOException ignored) { }
        });
    }

    void shutdown() {
        for (UUID id : jobs.keySet().toArray(new UUID[0])) cancel(id);
        disk.shutdown();
        try {
            disk.awaitTermination(5, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
