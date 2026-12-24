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
                    listScroll = 0;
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
            ctx.drawText(textRenderer, more, conX + conW - 6 - textRenderer.getWidth(more), conY + 4, Theme.VIOLET, false);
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
        addDrawableChild(new FlatButton(cx + cw - 60, cy, 60, 16, "Refresh", FlatButton.Style.NORMAL,
                b -> PanelNet.listDir(PanelState.dirPath)));
        label(x + 46, cy + 4, "/" + PanelState.dirPath, Theme.VIOLET);

        int top = cy + 22;
        int rows = Math.max(1, (cy + ch - top) / (ROW_H + 1));
        List<PanelState.Entry> list = PanelState.dir;
        if (!PanelState.dirLoaded) { label(cx, top + 4, "Loading...", Theme.MUTED); return; }
        if (list.isEmpty()) { label(cx, top + 4, "This folder is empty.", Theme.MUTED); }
        listScroll = clampScroll(listScroll, list.size(), rows);
        boolean canDelete = PanelState.has(Proto.P_DELETE);
        int delW = canDelete ? 40 : 0;
        for (int k = 0; k < rows && listScroll + k < list.size(); k++) {
            PanelState.Entry e = list.get(listScroll + k);
            String path = PanelState.dirPath.isEmpty() ? e.name() : PanelState.dirPath + "/" + e.name();
            int y = top + k * (ROW_H + 1);
            String right = e.dir() ? "folder" : size(e.size());
            addDrawableChild(new FlatButton(cx, y, cw - delW - (canDelete ? 2 : 0), ROW_H, (e.dir() ? "\u25B8 " : "  ") + e.name(),
                    FlatButton.Style.ROW, b -> {
                        if (e.dir()) PanelNet.listDir(path);
                        else PanelNet.readFile(path);
                    }).right(right, Theme.MUTED).color(e.dir() ? Theme.VIOLET : Theme.TEXT));
            if (canDelete) {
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
                Math.max(0, rightX - cx - 56)), Theme.VIOLET);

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
        int toggleW = 40, delW = 44;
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
            addDrawableChild(new FlatButton(cx + cw - toggleW - delW - 2, y, toggleW, ROW_H, off ? "Turn on" : "Turn off",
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
                {"Whitelist +", "wl_add"}, {"Whitelist -", "wl_remove"}};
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

        label(cx, top, "Online (" + PanelState.online.size() + ")", Theme.VIOLET);
        label(cx + (colW + 4), top, "Whitelist (" + PanelState.whitelist.size() + (PanelState.whitelistOn ? ", on)" : ", off)"), Theme.VIOLET);
        label(cx + (colW + 4) * 2, top, "Ops (" + PanelState.ops.size() + ")", Theme.VIOLET);
        label(cx + (colW + 4) * 3, top, "Banned (" + PanelState.bans.size() + ")", Theme.VIOLET);
        int y0 = top + 12;
        for (int k = 0; k < rows; k++) {
            int i = listScroll + k;
            int y = y0 + k * (ROW_H + 1);
            if (i < PanelState.online.size()) {
                PanelState.OnlinePlayer p = PanelState.online.get(i);
                addDrawableChild(new FlatButton(cx, y, colW, ROW_H, (p.op() ? "\u2605 " : "") + p.name(), FlatButton.Style.ROW,
                        b -> pickName(p.name())).right(p.mode().substring(0, Math.min(3, p.mode().length())) + " " + p.ping() + "ms", Theme.MUTED)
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
        if (key == GLFW.GLFW_KEY_ESCAPE && tab == Tab.FILES && editorDirty && !confirm("esc")) {
            PanelState.status(false, "You have unsaved changes. Press Esc again to close without saving.");
            return true;
        }
        return super.keyPressed(input);
    }

    @Override
    public void removed() {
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
        ctx.drawText(textRenderer, "Ingame Panel", 8, 7, Theme.VIOLET, false);
        String state;
        int stateColor;
        if (!PanelNet.canTalk()) { state = "Plugin not found"; stateColor = Theme.BAD; }
        else if (PanelState.authed) { state = "\u25CF " + PanelState.serverName; stateColor = Theme.GOOD; }
        else { state = "Not connected"; stateColor = Theme.WARN; }
        ctx.drawText(textRenderer, state, width - 8 - textRenderer.getWidth(state), 7, stateColor, false);
        if (PanelState.authed) {
            ctx.drawText(textRenderer, tab.label, SIDE + 8, 7, Theme.TEXT, false);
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
