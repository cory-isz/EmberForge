package emberforge.ingamepanel.client;

import net.minecraft.client.MinecraftClient;
import org.lwjgl.util.tinyfd.TinyFileDialogs;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.Normalizer;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;

/**
 * Sends files from this PC to the server, one at a time. A file goes over in small pieces, a few per
 * tick, and never more than the server has room for. Everything here runs on the game thread, except
 * the file chooser, which would freeze the game.
 */
public final class Uploader {
    private Uploader() {}

    private static final int PER_TICK = 4; // about 2 MB a second
    private static final long TIMEOUT_MS = 60_000;
    private static final int MAX_QUEUE = 50;

    private record Job(Path file, String folder, String name) {}

    private static final Deque<Job> queue = new ArrayDeque<>();
    private static Job job;
    private static int id, total, sent, stored;
    private static boolean ready, ended, asking;
    private static long lastHeard;
    private static InputStream in;
    private static volatile boolean choosing;
    private static int session; // bumps when the panel closes, so a chooser left open does nothing

    /** Goes up when the upload row needs other buttons, so the screen knows to rebuild. */
    public static int version;

    public static boolean busy() { return job != null; }
    /** The server already has a file with this name and we need an answer. */
    public static boolean asking() { return asking; }
    public static String name() { return job == null ? "" : job.name; }
    public static int waiting() { return queue.size(); }
    public static int percent() { return total <= 0 ? 0 : (int) (stored * 100L / total); }

    /** Opens the PC's file chooser. */
    public static void choose(String folder) {
        if (choosing) { PanelState.status(false, "The file chooser is already open. It may be behind the game."); return; }
        choosing = true;
        int opened = session;
        PanelState.status(true, "Pick a file. If you don't see the chooser, it's behind the game, or drag files in here.");
        Thread t = new Thread(() -> {
            String picked = null;
            boolean broke = false;
            try {
                picked = TinyFileDialogs.tinyfd_openFileDialog("Upload to the server", null, null, null, true);
            } catch (Throwable e) {
                broke = true;
            }
            String files = picked;
            boolean failed = broke;
            MinecraftClient.getInstance().execute(() -> {
                choosing = false;
                if (opened != session) return;
                if (failed) { PanelState.status(false, "The file chooser didn't open. Drag the file onto this window instead."); return; }
                if (files == null) { PanelState.status(true, "No file picked."); return; }
                List<Path> paths = new java.util.ArrayList<>();
                try {
                    for (String f : files.split("\\|")) if (!f.isEmpty()) paths.add(Path.of(f));
                } catch (java.nio.file.InvalidPathException e) {
                    PanelState.status(false, "Couldn't read that file name. Drag the file onto this window instead.");
                    return;
                }
                add(folder, paths);
            });
        }, "Ingame Panel file chooser");
        t.setDaemon(true);
        t.start();
    }

    public static void add(String folder, List<Path> files) {
        String skipped = null;
        for (Path f : files) {
            String name = f.getFileName() == null ? f.toString() : Normalizer.normalize(f.getFileName().toString(), Normalizer.Form.NFC);
            if (Files.isDirectory(f)) skipped = "Folders can't be uploaded, only files. Skipped " + name + ".";
            else if (queue.size() >= MAX_QUEUE) skipped = "Only " + MAX_QUEUE + " files can wait at once. Skipped " + name + ".";
            else queue.add(new Job(f, folder, name));
        }
        if (job == null) next();
        if (skipped != null) PanelState.status(false, skipped);
        version++;
    }

    private static void next() {
        closeFile();
        job = queue.poll();
        asking = false;
        version++;
        if (job != null) start(false);
    }

    private static void start(boolean replace) {
        closeFile();
        id++;
        sent = stored = total = 0;
        ready = ended = asking = false;
        lastHeard = System.currentTimeMillis();
        version++;
        try {
            long size = Files.size(job.file);
            if (size > Proto.MAX_UPLOAD) {
                finish(false, job.name + " is over the " + Proto.MAX_UPLOAD / (1024 * 1024) + " MB limit.");
                return;
            }
            in = Files.newInputStream(job.file);
            total = (int) size;
        } catch (IOException e) {
            finish(false, "Couldn't read " + job.name + " on your PC.");
            return;
        }
        PanelNet.send(new Proto.Out(Proto.UPLOAD_BEGIN).i(id).s(job.folder).s(job.name).i(total).z(replace));
    }

    private static void finish(boolean ok, String msg) {
        PanelState.status(ok, msg);
        next();
        // next() may have failed straight away with its own message; that one stays.
    }

    /** The player's answer to "already exists". */
    public static void answer(boolean replace) {
        if (!asking) return;
        if (replace) start(true);
        else finish(true, "Skipped " + job.name + ".");
    }

    /** Stops the current file and forgets the waiting ones. */
    public static void cancelAll() {
        if (job != null) {
            PanelNet.send(new Proto.Out(Proto.UPLOAD_CANCEL).i(id));
            PanelState.status(false, "Stopped uploading " + job.name + ".");
        }
        reset();
    }

    public static void reset() {
        queue.clear();
        closeFile();
        job = null;
        asking = false;
        session++;
        version++;
    }

    private static void closeFile() {
        if (in != null) {
            try { in.close(); } catch (IOException ignored) { }
            in = null;
        }
    }

    /** Every tick while the panel is open. */
    public static void tick() {
        if (job == null || asking) return;
        if (System.currentTimeMillis() - lastHeard > TIMEOUT_MS) {
            stop("The server stopped answering, so " + job.name + " wasn't uploaded.");
            return;
        }
        if (!ready || ended) return;
        try {
            for (int k = 0; k < PER_TICK && sent < total && sent - stored < Proto.CHUNK * Proto.UPLOAD_WINDOW; k++) {
                byte[] part = in.readNBytes(Math.min(Proto.CHUNK, total - sent));
                if (part.length == 0) { stop(job.name + " changed on your PC during the upload. Try again."); return; }
                PanelNet.send(new Proto.Out(Proto.UPLOAD_CHUNK).i(id).bytes(part));
                sent += part.length;
            }
            if (sent == total) {
                if (in.read() != -1) { stop(job.name + " changed on your PC during the upload. Try again."); return; }
                ended = true;
                closeFile();
                PanelNet.send(new Proto.Out(Proto.UPLOAD_END).i(id));
            }
        } catch (IOException e) {
            stop("Couldn't read " + job.name + " on your PC.");
        }
    }

    private static void stop(String why) {
        PanelNet.send(new Proto.Out(Proto.UPLOAD_CANCEL).i(id));
        finish(false, why);
    }

    /** @return the folder a file just landed in, or null */
    static String onServer(int forId, int state, int storedNow, String msg) {
        if (job == null || forId != id) return null; // about an upload we already stopped
        lastHeard = System.currentTimeMillis();
        switch (state) {
            case Proto.UP_READY -> ready = true;
            case Proto.UP_PROGRESS -> stored = storedNow;
            case Proto.UP_DONE -> {
                String folder = job.folder;
                finish(true, msg);
                return folder;
            }
            case Proto.UP_EXISTS -> {
                closeFile();
                asking = true;
                version++;
                PanelState.status(false, msg + " Replace or skip it in Files.");
            }
            default -> finish(false, msg);
        }
        return null;
    }
}
