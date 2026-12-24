package emberforge.ingamepanel.client;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.EditBoxWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.input.KeyInput;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class PanelScreen extends Screen {
    private enum Tab {
        CONSOLE("Console", Proto.P_CONSOLE),
        FILES("Files", Proto.P_FILES),
        PLUGINS("Plugins", Proto.P_PLUGINS),
        PLAYERS("Players", Proto.P_PLAYERS),
        SERVER("Server", Proto.P_SERVER);

        final String label;
        final int perm;
        Tab(String label, int perm) { this.label = label; this.perm = perm; }
    }

    private record Label(int x, int y, String text, int color) {}

    private static Tab lastTab = Tab.CONSOLE;
    private static final List<String> history = new ArrayList<>();

    private static final int TOP = 22, SIDE = 92, PAD = 6, STATUS = 14, ROW_H = 14;

    private Tab tab = lastTab;
    private boolean helloSent;
    private final List<Label> labels = new ArrayList<>();

    // content box, set in init()
    private int cx, cy, cw, ch;

    // console
    private TextFieldWidget commandField;
    private String commandText = "";
    private int historyAt = -1;
    private int consoleScroll; // wrapped lines scrolled up from the bottom
    private int wrappedFor = -1, wrappedWidth = -1;
    private final List<OrderedText> wrapped = new ArrayList<>();
    private final List<Integer> wrappedColor = new ArrayList<>();
    private int conX, conY, conW, conH;

    // lists
    private int listScroll;
    private String confirmKey;
    private long confirmAt;

    // files
    private EditBoxWidget editor;
    private String editorFor;
    private String editorText = "";
    private boolean editorDirty;
    private boolean prompting;      // the name box is open, for a new folder or a rename
    private String promptPath;      // what's being renamed, null for a new folder
    private String promptText = "";
    private String listedDir = "";
    private int uploadRowY = -1;
    private int uploadSeen;

    // plugins
    private String urlText = "";

    // players
    private String nameText = "";
    private String reasonText = "";

    // server
    private int ticks;

    public PanelScreen() {
        super(Text.literal("Ingame Panel"));
    }

    @Override
    public boolean shouldPause() {
        return false;
    }

    @Override
    protected void init() {
        labels.clear();
        uploadRowY = -1;
        uploadSeen = Uploader.version;
        cx = SIDE + PAD;
        cy = TOP + PAD;
        cw = width - cx - PAD;
        ch = height - cy - STATUS - PAD;

        if (!PanelNet.canTalk()) {
            addClose();
            return;
        }
        if (!helloSent) {
            helloSent = true;
            PanelNet.hello();
        }

        int y = TOP + PAD;
        for (Tab t : Tab.values()) {
            if (!PanelState.authed || !PanelState.has(t.perm)) continue;
            Tab target = t;
            addDrawableChild(new FlatButton(4, y, SIDE - 8, 18, t.label, FlatButton.Style.NAV, b -> switchTab(target))
                    .picked(t == tab));
            y += 20;
        }
        addClose();
        if (!PanelState.authed) return;

        if (!PanelState.has(tab.perm)) {
            for (Tab t : Tab.values()) if (PanelState.has(t.perm)) { tab = t; break; }
            if (!PanelState.has(tab.perm)) return;
        }
        switch (tab) {
            case CONSOLE -> buildConsole();
            case FILES -> buildFiles();
            case PLUGINS -> buildPlugins();
            case PLAYERS -> buildPlayers();
            case SERVER -> buildServer();
        }
    }

    private void addClose() {
        addDrawableChild(new FlatButton(4, height - STATUS - 22, SIDE - 8, 18, "Close", FlatButton.Style.NORMAL, b -> close()));
    }

    private void switchTab(Tab t) {
        if (t == tab) return;
        if (tab == Tab.FILES && editorDirty && !confirm("leave-editor")) {
            PanelState.status(false, "You have unsaved changes. Click the tab again to leave without saving.");
            return;
        }
        tab = t;
        lastTab = t;
        prompting = false;
        listScroll = 0;
        confirmKey = null;
        requestTab();
        clearAndInit();
    }

    /** Used by the screenshot test. */
    public void showTab(String name) {
        switchTab(Tab.valueOf(name));
    }

    private void requestTab() {
        switch (tab) {
            case CONSOLE -> { }
            case FILES -> {
                if (PanelState.filePath == null) PanelNet.listDir(PanelState.dirPath);
            }
            case PLUGINS -> PanelNet.plugins();
            case PLAYERS -> PanelNet.players();
            case SERVER -> PanelNet.info();
        }
    }

    /** Called by PanelNet when the server sends something. */
    public void onData(int op) {
        switch (op) {
            case Proto.AUTH -> {
                if (PanelState.authed) requestTab();
                clearAndInit();
            }
            case Proto.DIR, Proto.FILE -> {
                if (op == Proto.FILE) {
                    editorFor = PanelState.filePath;
                    editorText = PanelState.fileContent;
                    editorDirty = false;
                } else {
                    editorFor = null;
                    editorDirty = false;
                    if (!PanelState.dirPath.equals(listedDir)) {
                        listedDir = PanelState.dirPath;
                        listScroll = 0;
                        prompting = false;
                    }
                }
                if (tab == Tab.FILES) clearAndInit();
            }
            case Proto.PLUGIN_LIST -> { if (tab == Tab.PLUGINS) clearAndInit(); }
            case Proto.PLAYER_LIST -> { if (tab == Tab.PLAYERS) clearAndInit(); }
            case Proto.INFO -> { if (tab == Tab.SERVER) clearAndInit(); }
            default -> { }
        }
    }

    /** Two clicks within 4 seconds on the same thing. */
    private boolean confirm(String key) {
        long now = System.currentTimeMillis();
        if (key.equals(confirmKey) && now - confirmAt < 4000) {
            confirmKey = null;
            return true;
        }
        confirmKey = key;
        confirmAt = now;
        return false;
    }

    private boolean confirming(String key) {
        return key.equals(confirmKey) && System.currentTimeMillis() - confirmAt < 4000;
    }

    private void label(int x, int y, String text, int color) {
        labels.add(new Label(x, y, text, color));
    }

    private TextFieldWidget field(int x, int y, int w, String placeholder, String value, int max, java.util.function.Consumer<String> onChange) {
        TextFieldWidget f = new TextFieldWidget(textRenderer, x, y, w, 16, Text.literal(placeholder));
        f.setMaxLength(max);
        f.setText(value);
        f.setPlaceholder(Text.literal(placeholder));
        f.setChangedListener(onChange);
        return addDrawableChild(f);
    }

    // ---------------------------------------------------------------- console

    private void buildConsole() {
        int sendW = 50;
        conX = cx;
        conY = cy;
        conW = cw;
        conH = ch - 22;
        commandField = field(cx, cy + ch - 17, cw - sendW - 4, "Type a command (no /)", commandText, 1000, s -> commandText = s);
        addDrawableChild(new FlatButton(cx + cw - sendW, cy + ch - 18, sendW, 18, "Send", FlatButton.Style.ACCENT, b -> sendCommand()));
        setInitialFocus(commandField);
    }

    private void sendCommand() {
        String cmd = commandText.trim();
        if (cmd.isEmpty()) return;
        PanelNet.command(cmd);
        if (history.isEmpty() || !history.get(history.size() - 1).equals(cmd)) history.add(cmd);
        if (history.size() > 50) history.remove(0);
        historyAt = -1;
        commandText = "";
        consoleScroll = 0;
        if (commandField != null) commandField.setText("");
    }

    private void rewrapConsole() {
        int w = conW - 8;
        if (wrappedFor == PanelState.consoleVersion && wrappedWidth == w) return;
        wrappedFor = PanelState.consoleVersion;
        wrappedWidth = w;
        wrapped.clear();
        wrappedColor.clear();
        if (w < 20) return;
        for (String line : PanelState.console) {
            int color = Theme.TEXT;
            String upper = line.length() > 24 ? line.substring(0, 24) : line;
            if (upper.contains(" WARN]")) color = Theme.WARN;
            else if (upper.contains(" ERROR]") || upper.contains(" FATAL]")) color = Theme.BAD;
            else if (line.startsWith("    at ")) color = Theme.BAD;
            for (OrderedText part : textRenderer.wrapLines(Text.literal(line), w)) {
                wrapped.add(part);
                wrappedColor.add(color);
            }
        }
    }

    private void drawConsole(DrawContext ctx) {
        ctx.fill(conX, conY, conX + conW, conY + conH, Theme.CONSOLE_BG);
        Theme.outline(ctx, conX, conY, conW, conH, Theme.BORDER);
        rewrapConsole();
        int lineH = 10;
        int visible = Math.max(1, (conH - 8) / lineH);
        int maxScroll = Math.max(0, wrapped.size() - visible);
        consoleScroll = Math.max(0, Math.min(consoleScroll, maxScroll));
        int end = wrapped.size() - consoleScroll;
        int start = Math.max(0, end - visible);
        ctx.enableScissor(conX + 1, conY + 1, conX + conW - 1, conY + conH - 1);
        int y = conY + 4 + (visible - (end - start)) * lineH;
        for (int k = start; k < end; k++) {
            ctx.drawText(textRenderer, wrapped.get(k), conX + 4, y, wrappedColor.get(k), false);
            y += lineH;
        }
        ctx.disableScissor();
        if (wrapped.isEmpty()) {
            ctx.drawText(textRenderer, "Waiting for console output...", conX + 6, conY + 6, Theme.MUTED, false);
        }
        if (consoleScroll > 0) {
            String more = "Scrolled up " + consoleScroll + " lines";
            ctx.drawText(textRenderer, more, conX + conW - 6 - textRenderer.getWidth(more), conY + 4, Theme.HIGHLIGHT, false);
        }
    }

    // ---------------------------------------------------------------- files

    private void buildFiles() {
        if (PanelState.filePath != null && PanelState.filePath.equals(editorFor)) {
            buildEditor();
            return;
        }
        int x = cx;
        boolean atRoot = PanelState.dirPath.isEmpty();
        addDrawableChild(new FlatButton(x, cy, 40, 16, "Up", FlatButton.Style.NORMAL, b -> {
            String p = PanelState.dirPath;
            int cut = p.lastIndexOf('/');
            PanelNet.listDir(cut < 0 ? "" : p.substring(0, cut));
        }).enabled(!atRoot));
        int right = cx + cw - 48;
        addDrawableChild(new FlatButton(right, cy, 48, 16, "Refresh", FlatButton.Style.NORMAL,
                b -> PanelNet.listDir(PanelState.dirPath)));
        boolean canEdit = PanelState.has(Proto.P_EDIT);
        boolean tools = canEdit && PanelState.has(Proto.P_FILE_TOOLS);
        if (canEdit) {
            right -= 47;
            addDrawableChild(new FlatButton(right, cy, 44, 16, "Upload", FlatButton.Style.ACCENT, b -> {
                if (needsNewPlugin()) return;
                Uploader.choose(PanelState.dirPath);
            }));
            right -= 65;
            addDrawableChild(new FlatButton(right, cy, 62, 16, "New folder", FlatButton.Style.NORMAL, b -> {
                if (needsNewPlugin()) return;
                openPrompt(null, "");
            }));
        }
        label(x + 46, cy + 4, tail("/" + PanelState.dirPath, right - x - 50), Theme.HIGHLIGHT);

        int top = cy + 22;
        if (Uploader.busy()) { buildUploadRow(top); top += 20; }
        if (prompting) { buildPrompt(top); top += 20; }
        int rows = Math.max(1, (cy + ch - top) / (ROW_H + 1));
        List<PanelState.Entry> list = PanelState.dir;
        if (!PanelState.dirLoaded) { label(cx, top + 4, "Loading...", Theme.MUTED); return; }
        if (list.isEmpty()) { label(cx, top + 4, "This folder is empty.", Theme.MUTED); }
        listScroll = clampScroll(listScroll, list.size(), rows);
        boolean canDelete = PanelState.has(Proto.P_DELETE);
        int delW = canDelete ? 40 : 0;
        int renW = tools ? 44 : 0;
        int nameW = cw - (canDelete ? delW + 2 : 0) - (tools ? renW + 2 : 0);
        for (int k = 0; k < rows && listScroll + k < list.size(); k++) {
            PanelState.Entry e = list.get(listScroll + k);
            String path = PanelState.dirPath.isEmpty() ? e.name() : PanelState.dirPath + "/" + e.name();
            int y = top + k * (ROW_H + 1);
            String info = e.dir() ? "folder" : size(e.size());
            addDrawableChild(new FlatButton(cx, y, nameW, ROW_H, (e.dir() ? "\u25B8 " : "  ") + e.name(),
                    FlatButton.Style.ROW, b -> {
                        if (e.dir()) PanelNet.listDir(path);
                        else PanelNet.readFile(path);
                    }).right(info, Theme.MUTED).color(e.dir() ? Theme.HIGHLIGHT : Theme.TEXT));
            if (tools) {
                addDrawableChild(new FlatButton(cx + nameW + 2, y, renW, ROW_H, "Rename", FlatButton.Style.NORMAL,
                        b -> openPrompt(path, e.name())));
            }
            if (canDelete && !e.dir()) {
                String key = "del:" + path;
                addDrawableChild(new FlatButton(cx + cw - delW, y, delW, ROW_H, confirming(key) ? "Sure?" : "Delete",
                        FlatButton.Style.DANGER, b -> {
                            if (confirm(key)) {
                                PanelNet.delete(path);
                                PanelNet.listDir(PanelState.dirPath);
                            } else {
                                clearAndInit();
                            }
                        }));
            }
        }
        scrollHint(list.size(), rows);
    }

    /** True (with a message) when the server still has a plugin from before these buttons. */
    private boolean needsNewPlugin() {
        if (PanelState.has(Proto.P_FILE_TOOLS)) return false;
        PanelState.status(false, "Update IngamePanel on the server to 1.1.0 to use this.");
        return true;
    }

    /** The end of a long path says more than its start. */
    private String tail(String s, int w) {
        if (textRenderer.getWidth(s) <= w) return s;
        return "..." + textRenderer.trimToWidth(s, Math.max(0, w - textRenderer.getWidth("...")), true);
    }

    /** Opens the name box. Also used by the screenshot test. */
    public void openPrompt(String path, String text) {
        prompting = true;
        promptPath = path;
        promptText = text;
        clearAndInit();
    }

    private void closePrompt() {
        prompting = false;
        clearAndInit();
    }

    private void buildPrompt(int y) {
        boolean renaming = promptPath != null;
        TextFieldWidget f = field(cx, y, cw - 102, renaming ? "New name" : "Folder name", promptText, 200, s -> promptText = s);
        addDrawableChild(new FlatButton(cx + cw - 98, y, 48, 16, renaming ? "Rename" : "Create", FlatButton.Style.ACCENT, b -> submitPrompt()));
        addDrawableChild(new FlatButton(cx + cw - 48, y, 48, 16, "Cancel", FlatButton.Style.NORMAL, b -> closePrompt()));
        setInitialFocus(f);
    }

    private void submitPrompt() {
        String name = promptText.trim();
        if (name.isEmpty()) { PanelState.status(false, "Type a name first."); return; }
        if (promptPath != null) PanelNet.rename(promptPath, name);
        else PanelNet.makeFolder(PanelState.dirPath, name);
        PanelNet.listDir(PanelState.dirPath);
        closePrompt();
    }

    private void buildUploadRow(int y) {
        uploadRowY = y;
        if (Uploader.asking()) {
            addDrawableChild(new FlatButton(cx + cw - 98, y, 48, 16, "Replace", FlatButton.Style.DANGER, b -> Uploader.answer(true)));
            addDrawableChild(new FlatButton(cx + cw - 48, y, 48, 16, "Skip", FlatButton.Style.NORMAL, b -> Uploader.answer(false)));
        } else {
            addDrawableChild(new FlatButton(cx + cw - 48, y, 48, 16, "Cancel", FlatButton.Style.NORMAL, b -> Uploader.cancelAll()));
        }
    }

    private void drawUploadRow(DrawContext ctx) {
        boolean asking = Uploader.asking();
        int w = cw - (asking ? 102 : 52), y = uploadRowY;
        ctx.fill(cx, y, cx + w, y + 16, Theme.ROW);
        if (!asking) ctx.fill(cx, y, cx + w * Uploader.percent() / 100, y + 16, Theme.NAV_PICKED);
        Theme.outline(ctx, cx, y, w, 16, Theme.BORDER);
        String end = asking ? "already exists" : Uploader.percent() + "%"
                + (Uploader.waiting() > 0 ? ", " + Uploader.waiting() + " more" : "");
        int endW = textRenderer.getWidth(end);
        ctx.drawText(textRenderer, textRenderer.trimToWidth(Uploader.name(), Math.max(0, w - endW - 16)), cx + 5, y + 4, Theme.TEXT, false);
        ctx.drawText(textRenderer, end, cx + w - 5 - endW, y + 4, asking ? Theme.WARN : Theme.MUTED, false);
    }

    /** Files dragged from the PC onto the game window. */
    @Override
    public void onFilesDropped(List<java.nio.file.Path> files) {
        if (!PanelState.authed || tab != Tab.FILES || editorFor != null || !PanelState.dirLoaded) {
            PanelState.status(false, "Open the folder you want in Files, then drop the file there.");
            return;
        }
        if (!PanelState.has(Proto.P_EDIT)) { PanelState.status(false, "You can't upload files."); return; }
        if (needsNewPlugin()) return;
        Uploader.add(PanelState.dirPath, files);
    }

    private void buildEditor() {
        String path = PanelState.filePath;
        addDrawableChild(new FlatButton(cx, cy, 44, 16, "Back", FlatButton.Style.NORMAL, b -> {
            if (editorDirty && !confirm("back")) {
                PanelState.status(false, "You have unsaved changes. Click Back again to leave without saving.");
                clearAndInit();
                return;
            }
            PanelState.filePath = null;
            editorFor = null;
            editorDirty = false;
            PanelNet.listDir(PanelState.dirPath);
        }).right("", 0));
        int rightX = cx + cw;
        if (PanelState.fileEditable) {
            rightX -= 56;
            addDrawableChild(new FlatButton(rightX, cy, 56, 16, editorDirty ? "Save *" : "Save", FlatButton.Style.ACCENT, b -> {
                PanelNet.save(path, editorText);
                editorDirty = false;
                PanelState.fileContent = editorText;
                clearAndInit();
            }));
        }
        label(cx + 50, cy + 4, textRenderer.trimToWidth(path + (PanelState.fileEditable ? "" : "  (read only)"),
                Math.max(0, rightX - cx - 56)), Theme.HIGHLIGHT);

        editor = EditBoxWidget.builder()
                .x(cx)
                .y(cy + 22)
                .placeholder(Text.literal("Empty file"))
                .build(textRenderer, cw, ch - 22, Text.literal(path));
        editor.setMaxLength(Integer.MAX_VALUE);
        editor.setText(editorText);
        editor.setChangeListener(s -> {
            if (!s.equals(editorText)) {
                editorText = s;
                if (!editorDirty) {
                    editorDirty = true;
                }
            }
        });
        if (!PanelState.fileEditable) editor.active = false;
        addDrawableChild(editor);
    }

    // ---------------------------------------------------------------- plugins

    private void buildPlugins() {
        int btnW = 66;
        field(cx, cy + 1, cw - btnW * 2 - 8, "https:// link to a plugin .jar", urlText, 2000, s -> urlText = s);
        addDrawableChild(new FlatButton(cx + cw - btnW * 2 - 4, cy, btnW, 18, "Download", FlatButton.Style.ACCENT, b -> {
            if (urlText.isBlank()) { PanelState.status(false, "Paste a download link first."); return; }
            PanelNet.pluginAdd(urlText.trim());
            urlText = "";
            clearAndInit();
        }));
        addDrawableChild(new FlatButton(cx + cw - btnW, cy, btnW, 18, "Refresh", FlatButton.Style.NORMAL, b -> PanelNet.plugins()));
        label(cx, cy + 24, "Changes take effect after a restart.", Theme.MUTED);

        int top = cy + 36;
        int rows = Math.max(1, (cy + ch - top) / (ROW_H + 1));
        List<PanelState.PluginJar> list = PanelState.plugins;
        if (!PanelState.pluginsLoaded) { label(cx, top + 4, "Loading...", Theme.MUTED); return; }
        if (list.isEmpty()) label(cx, top + 4, "No plugin jars found.", Theme.MUTED);
        listScroll = clampScroll(listScroll, list.size(), rows);
        int toggleW = 52, delW = 44;
        for (int k = 0; k < rows && listScroll + k < list.size(); k++) {
            PanelState.PluginJar j = list.get(listScroll + k);
            int y = top + k * (ROW_H + 1);
            boolean off = j.file().toLowerCase(Locale.ROOT).endsWith(".disabled");
            int stateColor = switch (j.state()) {
                case "running" -> Theme.GOOD;
                case "failed" -> Theme.BAD;
                default -> Theme.WARN;
            };
            String title = j.name().isEmpty() ? j.file() : j.name() + " " + j.version();
            addDrawableChild(new FlatButton(cx, y, cw - toggleW - delW - 4, ROW_H, title, FlatButton.Style.ROW,
                    b -> PanelState.status(true, j.file() + " (" + size(j.size()) + ")"))
                    .right(j.state(), stateColor));
            addDrawableChild(new FlatButton(cx + cw - toggleW - delW - 2, y, toggleW, ROW_H, off ? "Enable" : "Disable",
                    FlatButton.Style.NORMAL, b -> PanelNet.pluginToggle(j.file())));
            String key = "pdel:" + j.file();
            addDrawableChild(new FlatButton(cx + cw - delW, y, delW, ROW_H, confirming(key) ? "Sure?" : "Delete",
                    FlatButton.Style.DANGER, b -> {
                        if (confirm(key)) PanelNet.pluginDelete(j.file());
                        clearAndInit();
                    }));
        }
        scrollHint(list.size(), rows);
    }

    // ---------------------------------------------------------------- players

    private void buildPlayers() {
        int half = (cw - 4) / 2;
        field(cx, cy + 1, half, "Player name", nameText, 32, s -> nameText = s);
        field(cx + half + 4, cy + 1, cw - half - 4, "Reason (kick or ban)", reasonText, 200, s -> reasonText = s);

        String[][] row1 = {{"Op", "op"}, {"Deop", "deop"}, {"Kick", "kick"}, {"Ban", "ban"}, {"Unban", "pardon"},
                {"WL add", "wl_add"}, {"WL remove", "wl_remove"}};
        String[][] row2 = {{"Survival", "gm_survival"}, {"Creative", "gm_creative"}, {"Adventure", "gm_adventure"},
                {"Spectator", "gm_spectator"}};
        actionRow(row1, cy + 22);
        actionRow(row2, cy + 42);

        int top = cy + 66;
        if (!PanelState.playersLoaded) { label(cx, top, "Loading...", Theme.MUTED); return; }
        int colW = (cw - 12) / 4;
        int rows = Math.max(1, (cy + ch - top - 12) / (ROW_H + 1));
        int longest = Math.max(Math.max(PanelState.online.size(), PanelState.whitelist.size()),
                Math.max(PanelState.ops.size(), PanelState.bans.size()));
        listScroll = clampScroll(listScroll, longest, rows);

        label(cx, top, "Online (" + PanelState.online.size() + ")", Theme.HIGHLIGHT);
        label(cx + (colW + 4), top, "Whitelist (" + PanelState.whitelist.size() + (PanelState.whitelistOn ? ", on)" : ", off)"), Theme.HIGHLIGHT);
        label(cx + (colW + 4) * 2, top, "Ops (" + PanelState.ops.size() + ")", Theme.HIGHLIGHT);
        label(cx + (colW + 4) * 3, top, "Banned (" + PanelState.bans.size() + ")", Theme.HIGHLIGHT);
        int y0 = top + 12;
        for (int k = 0; k < rows; k++) {
            int i = listScroll + k;
            int y = y0 + k * (ROW_H + 1);
            if (i < PanelState.online.size()) {
                PanelState.OnlinePlayer p = PanelState.online.get(i);
                addDrawableChild(new FlatButton(cx, y, colW, ROW_H, (p.op() ? "\u2605 " : "") + p.name(), FlatButton.Style.ROW,
                        b -> pickName(p.name())).right(p.ping() + "ms", Theme.MUTED)
                        .picked(p.name().equalsIgnoreCase(nameText)));
            }
            nameCell(PanelState.whitelist, i, cx + (colW + 4), y, colW);
            nameCell(PanelState.ops, i, cx + (colW + 4) * 2, y, colW);
            nameCell(PanelState.bans, i, cx + (colW + 4) * 3, y, colW);
        }
        scrollHint(longest, rows);
    }

    private void nameCell(List<String> list, int i, int x, int y, int w) {
        if (i >= list.size()) return;
        String n = list.get(i);
        addDrawableChild(new FlatButton(x, y, w, ROW_H, n, FlatButton.Style.ROW, b -> pickName(n))
                .picked(n.equalsIgnoreCase(nameText)));
    }

    private void pickName(String n) {
        nameText = n;
        clearAndInit();
    }

    private void actionRow(String[][] actions, int y) {
        int gap = 3;
        int w = (cw - gap * (actions.length - 1)) / actions.length;
        for (int k = 0; k < actions.length; k++) {
            String label = actions[k][0], action = actions[k][1];
            boolean risky = action.equals("ban");
            String key = "act:" + action + ":" + nameText;
            FlatButton.Style style = risky ? FlatButton.Style.DANGER : FlatButton.Style.NORMAL;
            addDrawableChild(new FlatButton(cx + k * (w + gap), y, w, 18, risky && confirming(key) ? "Sure?" : label, style, b -> {
                String name = nameText.trim();
                if (name.isEmpty()) { PanelState.status(false, "Type or pick a player name first."); return; }
                if (risky && !confirm(key)) { clearAndInit(); return; }
                PanelNet.playerAction(action, name, reasonText.trim());
                clearAndInit();
            }));
        }
    }

    // ---------------------------------------------------------------- server

    private void buildServer() {
        int bw = (cw - 9) / 4;
        addDrawableChild(new FlatButton(cx, cy, bw, 18, "Refresh", FlatButton.Style.NORMAL, b -> PanelNet.info()));
        addDrawableChild(new FlatButton(cx + (bw + 3), cy, bw, 18, PanelState.whitelistOn ? "Whitelist off" : "Whitelist on",
                FlatButton.Style.NORMAL, b -> PanelNet.serverAction(PanelState.whitelistOn ? "whitelist_off" : "whitelist_on")));
        addDrawableChild(new FlatButton(cx + (bw + 3) * 2, cy, bw, 18, "Save worlds", FlatButton.Style.NORMAL,
                b -> PanelNet.serverAction("save_all")));
        addDrawableChild(new FlatButton(cx + (bw + 3) * 3, cy, bw, 18, confirming("stop") ? "Sure? Stop" : "Stop server",
                FlatButton.Style.DANGER, b -> {
                    if (confirm("stop")) PanelNet.serverAction("stop");
                    clearAndInit();
                }));
        if (!PanelState.infoLoaded) { label(cx, cy + 30, "Loading...", Theme.MUTED); return; }
        int y = cy + 30;
        for (String[] row : PanelState.info) {
            label(cx + 4, y, row[0], Theme.MUTED);
            label(cx + 84, y, textRenderer.trimToWidth(row[1], Math.max(0, cw - 90)), Theme.TEXT);
            y += 14;
        }
        label(cx + 4, y + 6, "Stop warns players in chat and shuts down after 10 seconds.", Theme.MUTED);
    }

    // ---------------------------------------------------------------- shared

    private static int clampScroll(int scroll, int size, int rows) {
        return Math.max(0, Math.min(scroll, Math.max(0, size - rows)));
    }

    private void scrollHint(int size, int rows) {
        if (size > rows) {
            String t = (listScroll + 1) + "-" + Math.min(size, listScroll + rows) + " of " + size + " (scroll for more)";
            label(cx + cw - textRenderer.getWidth(t), cy + ch + 2, t, Theme.MUTED);
        }
    }

    private static String size(long bytes) {
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024 * 1024) return String.format(Locale.ROOT, "%.1f KB", bytes / 1024.0);
        return String.format(Locale.ROOT, "%.1f MB", bytes / (1024.0 * 1024.0));
    }

    @Override
    public void tick() {
        super.tick();
        ticks++;
        Uploader.tick();
        if (uploadSeen != Uploader.version) {
            uploadSeen = Uploader.version;
            if (tab == Tab.FILES && editorFor == null) clearAndInit();
        }
        if (PanelState.authed && tab == Tab.SERVER && ticks % 100 == 0) PanelNet.info();
        if (PanelState.authed && tab == Tab.PLAYERS && ticks % 200 == 0) PanelNet.players();
        // Drop an expired "Sure?" so the button reads normally again.
        if (confirmKey != null && System.currentTimeMillis() - confirmAt >= 4000) {
            confirmKey = null;
            if (tab != Tab.CONSOLE && !(tab == Tab.FILES && editorFor != null)) clearAndInit();
        }
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        if (mouseX >= cx && mouseX < cx + cw && mouseY >= cy && mouseY < cy + ch) {
            if (tab == Tab.CONSOLE) {
                consoleScroll += verticalAmount > 0 ? 3 : -3;
                if (consoleScroll < 0) consoleScroll = 0;
                return true;
            }
            if (tab != Tab.SERVER && !(tab == Tab.FILES && editorFor != null)) {
                int before = listScroll;
                listScroll = Math.max(0, listScroll + (verticalAmount > 0 ? -3 : 3));
                if (listScroll != before) clearAndInit();
                return true;
            }
        }
        return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
    }

    @Override
    public boolean keyPressed(KeyInput input) {
        int key = input.key();
        if (tab == Tab.CONSOLE && commandField != null && commandField.isFocused()) {
            if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
                sendCommand();
                return true;
            }
            if (key == GLFW.GLFW_KEY_UP && !history.isEmpty()) {
                historyAt = historyAt < 0 ? history.size() - 1 : Math.max(0, historyAt - 1);
                commandField.setText(history.get(historyAt));
                return true;
            }
            if (key == GLFW.GLFW_KEY_DOWN && historyAt >= 0) {
                historyAt++;
                if (historyAt >= history.size()) { historyAt = -1; commandField.setText(""); }
                else commandField.setText(history.get(historyAt));
                return true;
            }
        }
        if (prompting && tab == Tab.FILES && editorFor == null) {
            if (key == GLFW.GLFW_KEY_ESCAPE) { closePrompt(); return true; }
            if ((key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) && getFocused() instanceof TextFieldWidget) {
                submitPrompt();
                return true;
            }
        }
        return super.keyPressed(input);
    }

    /** Esc and the Close button both land here. */
    @Override
    public void close() {
        boolean unsaved = tab == Tab.FILES && editorDirty;
        if ((unsaved || Uploader.busy()) && !confirm("close")) {
            PanelState.status(false, unsaved ? "You have unsaved changes. Close again to leave without saving."
                    : "Still uploading " + Uploader.name() + ". Close again to stop it.");
            return;
        }
        super.close();
    }

    @Override
    public void removed() {
        Uploader.reset(); // the server drops a half-finished upload when it gets the close message
        PanelNet.close();
        super.removed();
    }

    // ---------------------------------------------------------------- drawing

    @Override
    public void renderBackground(DrawContext ctx, int mouseX, int mouseY, float delta) {
        drawFrame(ctx);
    }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        drawFrame(ctx);
        if (PanelState.authed && tab == Tab.CONSOLE && PanelState.has(Proto.P_CONSOLE)) drawConsole(ctx);
        super.render(ctx, mouseX, mouseY, delta);
        if (uploadRowY >= 0 && Uploader.busy()) drawUploadRow(ctx);
        drawOverlay(ctx);
    }

    private void drawFrame(DrawContext ctx) {
        ctx.fill(0, 0, width, height, Theme.BG);
        ctx.fill(0, 0, width, TOP, Theme.TOPBAR);
        ctx.fill(0, TOP - 1, width, TOP, Theme.BORDER);
        ctx.fill(0, TOP, SIDE, height, Theme.SIDEBAR);
        ctx.fill(SIDE - 1, TOP, SIDE, height, Theme.BORDER);
        ctx.fill(SIDE, height - STATUS, width, height - STATUS + 1, Theme.BORDER);
    }

    private void drawOverlay(DrawContext ctx) {
        ctx.drawText(textRenderer, "Ingame Panel", 8, 7, Theme.HIGHLIGHT, false);
        String state;
        int stateColor;
        if (!PanelNet.canTalk()) { state = "Plugin not found"; stateColor = Theme.BAD; }
        else if (PanelState.authed) { state = "\u25CF " + PanelState.serverName; stateColor = Theme.GOOD; }
        else { state = "Not connected"; stateColor = Theme.WARN; }
        ctx.drawText(textRenderer, state, width - 8 - textRenderer.getWidth(state), 7, stateColor, false);
        if (PanelState.authed) {
            ctx.drawText(textRenderer, tab.label, SIDE + 8, 7, Theme.TEXT, false);
            if (Uploader.busy() && uploadRowY < 0) {
                String up = Uploader.asking() ? "Upload needs an answer in Files" : "Uploading " + Uploader.percent() + "%";
                ctx.drawText(textRenderer, up, SIDE + 16 + textRenderer.getWidth(tab.label), 7, Theme.HIGHLIGHT, false);
            }
        }

        if (!PanelNet.canTalk()) {
            center(ctx, "This server doesn't have the IngamePanel plugin.", cy + 20, Theme.TEXT);
            center(ctx, "Install IngamePanel on the server, then reopen this.", cy + 34, Theme.MUTED);
        } else if (!PanelState.authed) {
            center(ctx, PanelState.authMessage, cy + 20, Theme.TEXT);
        }

        for (Label l : labels) ctx.drawText(textRenderer, l.text(), l.x(), l.y(), l.color(), false);

        if (!PanelState.status.isEmpty() && System.currentTimeMillis() - PanelState.statusAt < 8000) {
            String s = textRenderer.trimToWidth(PanelState.status, Math.max(0, width - SIDE - 16));
            ctx.drawText(textRenderer, s, SIDE + 8, height - STATUS + 4, PanelState.statusOk ? Theme.GOOD : Theme.BAD, false);
        }
    }

    private void center(DrawContext ctx, String text, int y, int color) {
        String t = textRenderer.trimToWidth(text, Math.max(0, cw - 8));
        ctx.drawText(textRenderer, t, cx + (cw - textRenderer.getWidth(t)) / 2, y, color, false);
    }
}
