package emberforge.ingamepanel.client;

import net.minecraft.client.gui.DrawContext;

/** Dark gray and orange colours, ARGB. */
public final class Theme {
    private Theme() {}

    public static final int BG = 0xF0121212;
    public static final int TOPBAR = 0xFF1C1C1C;
    public static final int SIDEBAR = 0xFF181818;
    public static final int PANEL = 0xFF202020;
    public static final int CONSOLE_BG = 0xFF0D0D0D;
    public static final int BORDER = 0xFF3A3A3A;
    public static final int ROW = 0xFF242424;
    public static final int ROW_HOT = 0xFF333333;
    public static final int NAV_PICKED = 0xFF3A2A1C;
    public static final int BUTTON = 0xFF2B2B2B;
    public static final int BUTTON_HOT = 0xFF3D3D3D;
    public static final int ACCENT = 0xFFC2570C;
    public static final int ACCENT_HOT = 0xFFD9640F;
    public static final int DANGER_BG = 0xFF3A1818;
    public static final int DANGER_HOT = 0xFF5C2222;
    public static final int TEXT = 0xFFEDEDED;
    public static final int MUTED = 0xFFA0A0A0;
    public static final int HIGHLIGHT = 0xFFFF9A3C;
    public static final int GOOD = 0xFF4ADE80;
    public static final int BAD = 0xFFF87171;
    public static final int WARN = 0xFFFDE047;

    public static void outline(DrawContext ctx, int x, int y, int w, int h, int color) {
        ctx.fill(x, y, x + w, y + 1, color);
        ctx.fill(x, y + h - 1, x + w, y + h, color);
        ctx.fill(x, y + 1, x + 1, y + h - 1, color);
        ctx.fill(x + w - 1, y + 1, x + w, y + h - 1, color);
    }
}
