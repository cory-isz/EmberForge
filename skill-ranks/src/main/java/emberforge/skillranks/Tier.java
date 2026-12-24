package emberforge.skillranks;

import java.util.Locale;

/** The seven tiers, lowest first. */
public enum Tier {
    F(0x9E9E9E), E(0xA1887F), D(0x66BB6A), C(0x42A5F5), B(0xAB47BC), A(0xFFA726), S(0xFFD600);

    private final int color;

    Tier(int color) {
        this.color = color;
    }

    public int color() {
        return color;
    }

    /** The tier above this one, or null for S. */
    public Tier next() {
        return this == S ? null : values()[ordinal() + 1];
    }

    static Tier parse(String text) {
        try {
            return valueOf(text.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
