package emberforge.ingamepanel.client;

import net.minecraft.client.gui.DrawContext;

/** Dark violet colours, ARGB. */
public final class Theme {
    private Theme() {}

    public static final int BG = 0xF00F0D15;
    public static final int TOPBAR = 0xFF17141F;
    public static final int SIDEBAR = 0xFF14111B;
    public static final int PANEL = 0xFF1B1826;
    public static final int CONSOLE_BG = 0xFF0C0A12;
    public static final int BORDER = 0xFF2E2842;
    public static final int ROW = 0xFF201C2C;
    public static final int ROW_HOT = 0xFF2C2640;
    public static final int NAV_PICKED = 0xFF2A2240;
    public static final int BUTTON = 0xFF262136;
    public static final int BUTTON_HOT = 0xFF332B4A;
    public static final int ACCENT = 0xFF7C4DDB;
    public static final int ACCENT_HOT = 0xFF9466F0;
    public static final int DANGER_BG = 0xFF3A1820;
    public static final int DANGER_HOT = 0xFF5A2230;
    public static final int TEXT = 0xFFE7E2F3;
    public static final int MUTED = 0xFF948DAA;
    public static final int VIOLET = 0xFFB79CFF;
    public static final int GOOD = 0xFF4ADE80;
    public static final int BAD = 0xFFF87171;
    public static final int WARN = 0xFFFACC15;

    public static void outline(DrawContext ctx, int x, int y, int w, int h, int color) {
        ctx.fill(x, y, x + w, y + 1, color);
        ctx.fill(x, y + h - 1, x + w, y + h, color);
        ctx.fill(x, y + 1, x + 1, y + h - 1, color);
        ctx.fill(x + w - 1, y + 1, x + w, y + h - 1, color);
    }
}
