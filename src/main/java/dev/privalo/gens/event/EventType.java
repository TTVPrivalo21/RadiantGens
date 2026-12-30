package dev.privalo.gens.event;

import java.util.Locale;

/** Dynamic generator events (config.yml → events.types.&lt;TYPE&gt;). */
public enum EventType {
    /** Extra sell multiplier on every sale. */
    SELL_MULTIPLIER,
    /** Generators temporarily produce the drops of a higher tier. */
    GENERATOR_UPGRADE,
    /** Generators produce faster (interval divided by the multiplier). */
    GENERATOR_SPEED,
    /** Generated item amounts are multiplied. */
    DROP_MULTIPLIER,
    /** Generators produce the drops of random other tiers. */
    MIXED_UP;

    public static EventType parse(String text) {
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
