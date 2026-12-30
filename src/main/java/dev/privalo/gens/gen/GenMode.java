package dev.privalo.gens.gen;

import java.util.Locale;

/** Per-generator delivery mode, toggled from the generator menu. */
public enum GenMode {
    /** Server chain: owner auto-sell → adjacent containers → stacked ground item / virtual buffer. */
    AUTO,
    /** Everything goes to the generator's virtual storage (collect from its menu). */
    STORAGE,
    /** Always dropped on top of the generator as one stacked item entity. */
    GROUND;

    public String key() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static GenMode parse(String text) {
        if (text == null) {
            return AUTO;
        }
        try {
            return valueOf(text.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            return AUTO;
        }
    }
}
