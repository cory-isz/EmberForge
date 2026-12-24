package emberforge.ingamepanel.client;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.DrawnTextConsumer;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.widget.ButtonWidget;

/** A flat, dark button in the panel's colours instead of the stone vanilla button. */
public class FlatButton extends ButtonWidget {
    public enum Style { NORMAL, ACCENT, DANGER, NAV, ROW }

    private final Style style;
    private boolean picked;
    private String right = "";
    private int rightColor = Theme.MUTED;
    private int textColor = 0;

    public FlatButton(int x, int y, int w, int h, String label, Style style, PressAction onPress) {
        super(x, y, w, h, net.minecraft.text.Text.literal(label), onPress, DEFAULT_NARRATION_SUPPLIER);
        this.style = style;
    }

    public FlatButton picked(boolean picked) { this.picked = picked; return this; }
    public FlatButton right(String text, int color) { this.right = text == null ? "" : text; this.rightColor = color; return this; }
    public FlatButton color(int color) { this.textColor = color; return this; }
    public FlatButton enabled(boolean on) { this.active = on; return this; }

    /** The vanilla label is replaced by the one drawn in drawIcon. */
    @Override
    protected void drawLabel(DrawnTextConsumer consumer) {
    }

    /** Drawn over the vanilla button sprite, covering it fully. */
    @Override
    protected void drawIcon(DrawContext ctx, int mouseX, int mouseY, float delta) {
        TextRenderer tr = MinecraftClient.getInstance().textRenderer;
        int x = getX(), y = getY(), w = getWidth(), h = getHeight();
        boolean hot = this.active && this.isSelected();

        int bg;
        int border = Theme.BORDER;
        switch (style) {
            case ACCENT -> { bg = hot ? Theme.ACCENT_HOT : Theme.ACCENT; border = bg; }
            case DANGER -> { bg = hot ? Theme.DANGER_HOT : Theme.DANGER_BG; border = Theme.BAD; }
            case NAV -> { bg = picked ? Theme.NAV_PICKED : (hot ? Theme.ROW_HOT : Theme.SIDEBAR); border = 0; }
            case ROW -> { bg = hot ? Theme.ROW_HOT : (picked ? Theme.NAV_PICKED : Theme.ROW); border = 0; }
            default -> bg = hot ? Theme.BUTTON_HOT : Theme.BUTTON;
        }
        ctx.fill(x, y, x + w, y + h, bg);
        if (border != 0) Theme.outline(ctx, x, y, w, h, border);
        if (style == Style.NAV && picked) ctx.fill(x, y, x + 2, y + h, Theme.ACCENT);

        int color = textColor != 0 ? textColor : (this.active ? Theme.TEXT : Theme.MUTED);
        int ty = y + (h - 8) / 2;
        String label = getMessage().getString();
        if (style == Style.NAV || style == Style.ROW) {
            int rightW = right.isEmpty() ? 0 : tr.getWidth(right) + 8;
            // When the row is too narrow for both, the name wins and the extra text is dropped.
            boolean showRight = rightW > 0 && tr.getWidth(label) <= w - 10 - rightW;
            String left = tr.trimToWidth(label, Math.max(0, w - 10 - (showRight ? rightW : 0)));
            ctx.drawText(tr, left, x + 6, ty, color, false);
            if (showRight) {
                String r = tr.trimToWidth(right, Math.max(0, w - 12));
                ctx.drawText(tr, r, x + w - 4 - tr.getWidth(r), ty, rightColor, false);
            }
        } else {
            String text = tr.trimToWidth(label, Math.max(0, w - 6));
            ctx.drawText(tr, text, x + (w - tr.getWidth(text)) / 2, ty, color, false);
        }
    }
}
