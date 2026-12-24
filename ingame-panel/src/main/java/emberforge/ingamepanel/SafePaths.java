package emberforge.ingamepanel;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.LinkOption;
import java.nio.file.Path;

/** Keeps every file action inside the server folder, symlinks included. */
public final class SafePaths {
    private final Path root;
    private final Path realRoot;

    public SafePaths(Path root) throws IOException {
        this.root = root.toAbsolutePath().normalize();
        this.realRoot = this.root.toRealPath();
    }

    public Path root() { return root; }

    /** Resolves a client path ("" or "plugins/X/config.yml"), or returns null if it leaves the server folder. */
    public Path resolve(String rel) {
        if (rel == null || rel.indexOf('\0') >= 0 || rel.length() > 1024) return null;
        String clean = rel.replace('\\', '/');
        while (clean.startsWith("/")) clean = clean.substring(1);
        Path p;
        try {
            p = root.resolve(clean).normalize();
        } catch (InvalidPathException e) {
            return null;
        }
        if (!p.startsWith(root)) return null;
        // Follow symlinks for anything that exists (and for the parent of anything that doesn't).
        // A dangling symlink makes toRealPath throw, which also refuses it.
        try {
            if (Files.exists(p, LinkOption.NOFOLLOW_LINKS)) {
                if (!p.toRealPath().startsWith(realRoot)) return null;
            } else {
                Path parent = p.getParent();
                if (parent != null && Files.exists(parent) && !parent.toRealPath().startsWith(realRoot)) return null;
            }
        } catch (IOException e) {
            return null;
        }
        return p;
    }

    /** Path relative to the server folder with / separators, "" for the root. */
    public String rel(Path p) {
        String r = root.relativize(p.toAbsolutePath().normalize()).toString().replace('\\', '/');
        return r;
    }
}
