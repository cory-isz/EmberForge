package emberforge.ingamepanel.client;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;

/**
 * Wire format shared with the Ingame Panel mod (keep both copies identical).
 * Every message is: one op byte, then fields. Strings are an int byte length
 * followed by UTF-8 bytes.
 */
public final class Proto {
    private Proto() {}

    public static final String CHANNEL = "ingamepanel:main";
    public static final int VERSION = 1;

    // Client -> server
    public static final int HELLO = 1;          // int version
    public static final int CLOSE = 2;
    public static final int CMD = 3;            // str command
    public static final int LIST_DIR = 4;       // str path
    public static final int READ_FILE = 5;      // str path
    public static final int SAVE_BEGIN = 6;     // str path, int total bytes
    public static final int SAVE_CHUNK = 7;     // bytes
    public static final int SAVE_END = 8;
    public static final int DELETE = 9;         // str path
    public static final int PLUGINS = 10;
    public static final int PLUGIN_TOGGLE = 11; // str file name
    public static final int PLUGIN_DELETE = 12; // str file name
    public static final int PLUGIN_ADD_URL = 13;// str url
    public static final int PLAYERS = 14;
    public static final int PLAYER_ACTION = 15; // str action, str name, str reason
    public static final int SERVER_INFO = 16;
    public static final int SERVER_ACTION = 17; // str action
    // Plugin 1.1.0 and up (P_FILE_TOOLS). Older plugins ignore these.
    public static final int RENAME = 18;        // str path, str new name
    public static final int MKDIR = 19;         // str parent path, str name
    public static final int UPLOAD_BEGIN = 20;  // int id, str folder, str name, int total bytes, bool replace
    public static final int UPLOAD_CHUNK = 21;  // int id, bytes
    public static final int UPLOAD_END = 22;    // int id
    public static final int UPLOAD_CANCEL = 23; // int id

    // Server -> client
    public static final int AUTH = 100;        // bool ok, str message, int perms bitmask
    public static final int CONSOLE = 101;     // bool reset, int n, n x str
    public static final int DIR = 102;         // str path, int n, n x (str name, bool dir, long size, long modified)
    public static final int FILE = 103;        // str path, bool editable, str content
    public static final int RESULT = 104;      // bool ok, str message
    public static final int PLUGIN_LIST = 105; // int n, n x (str file, long size, str state, str name, str version)
    public static final int PLAYER_LIST = 106; // bool whitelistOn, int n, n x (str name, bool op, str mode, int ping, str world), then 3 lists of str: whitelist, ops, bans
    public static final int INFO = 107;        // int n, n x (str label, str value), bool whitelistOn
    public static final int UPLOAD = 108;      // int id, int state (UP_*), int bytes stored, str message

    public static final int UP_READY = 0, UP_PROGRESS = 1, UP_DONE = 2, UP_FAILED = 3, UP_EXISTS = 4;

    // Permission bits sent in AUTH so the mod can hide what you can't use.
    public static final int P_CONSOLE = 1, P_FILES = 2, P_EDIT = 4, P_DELETE = 8,
            P_PLUGINS = 16, P_PLAYERS = 32, P_SERVER = 64;
    /** Not a permission: this plugin knows rename, new folder and upload. */
    public static final int P_FILE_TOOLS = 128;

    /** Client to server packets are capped at 32767 bytes, so saves go in chunks of this size. */
    public static final int CHUNK = 24_000;

    public static final int MAX_UPLOAD = 64 * 1024 * 1024;
    /** How many upload chunks may be on their way before the server has stored them. */
    public static final int UPLOAD_WINDOW = 12;

    public static final class Out {
        private final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        private final DataOutputStream out = new DataOutputStream(bytes);

        public Out(int op) { b(op); }

        public Out b(int v) { try { out.writeByte(v); } catch (IOException e) { throw new UncheckedIOException(e); } return this; }
        public Out i(int v) { try { out.writeInt(v); } catch (IOException e) { throw new UncheckedIOException(e); } return this; }
        public Out l(long v) { try { out.writeLong(v); } catch (IOException e) { throw new UncheckedIOException(e); } return this; }
        public Out z(boolean v) { try { out.writeBoolean(v); } catch (IOException e) { throw new UncheckedIOException(e); } return this; }
        public Out s(String v) {
            byte[] d = (v == null ? "" : v).getBytes(StandardCharsets.UTF_8);
            i(d.length);
            raw(d);
            return this;
        }
        public Out bytes(byte[] d) { i(d.length); raw(d); return this; }
        private void raw(byte[] d) { try { out.write(d); } catch (IOException e) { throw new UncheckedIOException(e); } }

        public int size() { return bytes.size(); }
        public byte[] build() { return bytes.toByteArray(); }
    }

    public static final class In {
        private final DataInputStream in;
        private final int length;

        public In(byte[] data) {
            this.in = new DataInputStream(new ByteArrayInputStream(data));
            this.length = data.length;
        }

        public int op() throws IOException { return in.readUnsignedByte(); }
        public int i() throws IOException { return in.readInt(); }
        public long l() throws IOException { return in.readLong(); }
        public boolean z() throws IOException { return in.readBoolean(); }

        public String s() throws IOException {
            return new String(bytes(), StandardCharsets.UTF_8);
        }

        public byte[] bytes() throws IOException {
            int n = in.readInt();
            if (n < 0 || n > length || n > in.available()) throw new IOException("bad length " + n);
            byte[] d = new byte[n];
            in.readFully(d);
            return d;
        }
    }
}
