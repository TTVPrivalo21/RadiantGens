package dev.privalo.gens.hoe;

import java.util.Locale;

/** Upgradable harvester hoe enchants (hoes.yml → enchants.&lt;id&gt;). */
public enum HoeEnchant {
    /** Extra crop drops (fortune). */
    HARVEST_BOOST,
    /** Extra chance to find tokens per harvested crop. */
    TOKEN_FINDER,
    /** Chance to run a crate-key command per harvested crop. */
    KEY_FINDER,
    /** Harvests a square around the broken crop (3x3, 5x5, ...). */
    AREA_HARVESTER,
    /** Haste while holding the hoe. */
    HASTE,
    /** Speed while holding the hoe. */
    SPEED,
    /** Sells the harvested drops instantly (extra multiplier per level). */
    AUTO_SELL;

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static HoeEnchant parse(String text) {
        if (text == null) {
            return null;
        }
        try {
            return valueOf(text.trim().toUpperCase(Locale.ROOT).replace('-', '_'));
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }
}
