package dev.privalo.gens.data;

import java.util.EnumMap;
import java.util.Map;
import java.util.UUID;

/**
 * Mutable per-player data, only touched on the main thread. Storage threads only ever see the immutable
 * {@link Record} returned by {@link #snapshot()}.
 */
public final class PlayerData {

    /** Immutable copy written by the storage thread. */
    public record Record(UUID uuid, String name, long tokens, int extraSlots, double multiplier, boolean starterGiven,
                         int highestTier, double totalSold, String settings, int prestige) {
    }

    private final UUID uuid;
    private String name;
    private long tokens;
    private int extraSlots;
    private double multiplier;
    private boolean starterGiven;
    private int highestTier;
    private double totalSold;
    private int prestige;
    private final Map<Setting, Boolean> settings = new EnumMap<>(Setting.class);
    private boolean dirty;

    public PlayerData(UUID uuid, String name) {
        this.uuid = uuid;
        this.name = name == null ? "?" : name;
    }

    public static PlayerData of(Record record) {
        PlayerData data = new PlayerData(record.uuid(), record.name());
        data.tokens = Math.max(0, record.tokens());
        data.extraSlots = Math.max(0, record.extraSlots());
        data.multiplier = Math.max(0, record.multiplier());
        data.starterGiven = record.starterGiven();
        data.highestTier = Math.max(0, record.highestTier());
        data.totalSold = Math.max(0, record.totalSold());
        data.prestige = Math.max(0, record.prestige());
        data.decodeSettings(record.settings());
        return data;
    }

    public Record snapshot() {
        return new Record(uuid, name, tokens, extraSlots, multiplier, starterGiven, highestTier, totalSold, encodeSettings(), prestige);
    }

    private String encodeSettings() {
        StringBuilder out = new StringBuilder();
        for (Map.Entry<Setting, Boolean> entry : settings.entrySet()) {
            if (!out.isEmpty()) {
                out.append(';');
            }
            out.append(entry.getKey().key()).append('=').append(entry.getValue() ? '1' : '0');
        }
        return out.toString();
    }

    private void decodeSettings(String text) {
        if (text == null || text.isBlank()) {
            return;
        }
        for (String part : text.split(";")) {
            String[] kv = part.split("=", 2);
            Setting setting = kv.length == 2 ? Setting.byKey(kv[0].trim()) : null;
            if (setting != null) {
                settings.put(setting, kv[1].trim().equals("1"));
            }
        }
    }

    public UUID uuid() {
        return uuid;
    }

    public String name() {
        return name;
    }

    public void setName(String name) {
        if (name != null && !name.equals(this.name)) {
            this.name = name;
            dirty = true;
        }
    }

    public long tokens() {
        return tokens;
    }

    public void setTokens(long tokens) {
        this.tokens = Math.max(0, tokens);
        dirty = true;
    }

    public void addTokens(long amount) {
        setTokens(tokens + amount);
    }

    /** Takes tokens when there are enough; returns false (and changes nothing) otherwise. */
    public boolean takeTokens(long amount) {
        if (amount < 0 || tokens < amount) {
            return false;
        }
        setTokens(tokens - amount);
        return true;
    }

    public int extraSlots() {
        return extraSlots;
    }

    public void setExtraSlots(int extraSlots) {
        this.extraSlots = Math.max(0, extraSlots);
        dirty = true;
    }

    /** Personal multiplier bonus added on top of permission multipliers (0.25 = +25 %). */
    public double multiplier() {
        return multiplier;
    }

    public void setMultiplier(double multiplier) {
        this.multiplier = Math.max(0, Math.round(multiplier * 1000.0) / 1000.0);
        dirty = true;
    }

    public boolean starterGiven() {
        return starterGiven;
    }

    public void setStarterGiven(boolean starterGiven) {
        this.starterGiven = starterGiven;
        dirty = true;
    }

    /** Highest generator tier the player has placed or upgraded to (unlocks the shop progressively). */
    public int highestTier() {
        return highestTier;
    }

    public void unlockTier(int tier) {
        if (tier > highestTier) {
            highestTier = tier;
            dirty = true;
        }
    }

    public double totalSold() {
        return totalSold;
    }

    public void addSold(double amount) {
        if (amount > 0) {
            totalSold += amount;
            dirty = true;
        }
    }

    /** Best harvester hoe prestige reached (gives a permanent sell bonus). */
    public int prestige() {
        return prestige;
    }

    public void raisePrestige(int prestige) {
        if (prestige > this.prestige) {
            this.prestige = prestige;
            dirty = true;
        }
    }

    public boolean setting(Setting setting) {
        return settings.getOrDefault(setting, setting.def());
    }

    public void toggle(Setting setting) {
        settings.put(setting, !setting(setting));
        dirty = true;
    }

    public boolean dirty() {
        return dirty;
    }

    public void clean() {
        dirty = false;
    }

    public void markDirty() {
        dirty = true;
    }
}
