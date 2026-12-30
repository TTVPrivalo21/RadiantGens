package dev.privalo.gens.data;

import java.util.Locale;

/** Personal toggles a player changes in the settings menu (stored as a compact "key=0/1" string). */
public enum Setting {
    AUTO_SELL(false),
    CORRUPTION_ALERTS(true),
    EVENT_ALERTS(true),
    EVENT_BOSSBAR(true),
    SOUNDS(true),
    HARVEST_ACTIONBAR(true),
    SELL_SUMMARY(true);

    private final boolean def;

    Setting(boolean def) {
        this.def = def;
    }

    public boolean def() {
        return def;
    }

    /** Key used in gui.yml → settings.&lt;key&gt; and in storage ("auto-sell"). */
    public String key() {
        return name().toLowerCase(Locale.ROOT).replace('_', '-');
    }

    public static Setting byKey(String key) {
        for (Setting setting : values()) {
            if (setting.key().equalsIgnoreCase(key)) {
                return setting;
            }
        }
        return null;
    }
}
