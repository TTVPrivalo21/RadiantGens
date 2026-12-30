package dev.privalo.gens.gui;

import dev.privalo.gens.gen.Generator;

import java.util.Locale;

/** Filter of the generator lists (player list and admin explorer), cycled with one button. */
public enum GenFilter {
    ALL,
    ACTIVE,
    CORRUPTED,
    STORED;

    public boolean test(Generator gen) {
        return switch (this) {
            case ALL -> true;
            case ACTIVE -> !gen.corrupted() && gen.tier() != null;
            case CORRUPTED -> gen.corrupted();
            case STORED -> gen.storedTotal() > 0;
        };
    }

    public GenFilter next() {
        GenFilter[] values = values();
        return values[(ordinal() + 1) % values.length];
    }

    /** gui.yml → filters.&lt;key&gt;. */
    public String key() {
        return name().toLowerCase(Locale.ROOT);
    }
}
