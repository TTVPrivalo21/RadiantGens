package dev.privalo.gens.gen;

import dev.privalo.gens.data.GenRecord;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Item;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** A generator placed in the world. Runtime state only touched on the main thread. */
public final class Generator {

    private final String world;
    private final int x;
    private final int y;
    private final int z;
    private final UUID owner;
    private final long placedAt;
    private String tierId;
    private GenTier tier;
    private boolean corrupted;
    private int level;
    private GenMode mode = GenMode.AUTO;
    private final Map<String, Long> stored = new LinkedHashMap<>();
    /** Next generation time (epoch ms); 0 = as soon as possible. Not persisted. */
    private long nextAt;
    /** Last item entity this generator dropped, reused to stack new drops instead of spawning more entities. */
    private Item lastDrop;

    public Generator(String world, int x, int y, int z, UUID owner, String tierId, GenTier tier, boolean corrupted, long placedAt) {
        this.world = world;
        this.x = x;
        this.y = y;
        this.z = z;
        this.owner = owner;
        this.tierId = tierId;
        this.tier = tier;
        this.corrupted = corrupted;
        this.placedAt = placedAt;
    }

    public static Generator of(GenRecord record, GenRegistry registry) {
        Generator gen = new Generator(record.world(), record.x(), record.y(), record.z(), record.owner(), record.tier(),
                registry.get(record.tier()), record.corrupted(), record.placedAt());
        gen.decodeStored(record.stored());
        gen.level = Math.max(0, record.level());
        gen.mode = GenMode.parse(record.mode());
        return gen;
    }

    public GenRecord record() {
        return new GenRecord(world, x, y, z, owner, tierId, corrupted, placedAt, encodeStored(), level, mode.name());
    }

    private String encodeStored() {
        StringBuilder out = new StringBuilder();
        for (Map.Entry<String, Long> entry : stored.entrySet()) {
            if (!out.isEmpty()) {
                out.append(';');
            }
            out.append(entry.getKey()).append('=').append(entry.getValue());
        }
        return out.toString();
    }

    private void decodeStored(String text) {
        if (text == null || text.isBlank()) {
            return;
        }
        for (String part : text.split(";")) {
            int eq = part.lastIndexOf('=');
            if (eq <= 0) {
                continue;
            }
            try {
                long amount = Long.parseLong(part.substring(eq + 1).trim());
                if (amount > 0) {
                    stored.merge(part.substring(0, eq).trim(), amount, Long::sum);
                }
            } catch (NumberFormatException ex) {
                stored.remove(part.substring(0, eq).trim());
            }
        }
    }

    public String id() {
        return GenRecord.id(world, x, y, z);
    }

    public String world() {
        return world;
    }

    public int x() {
        return x;
    }

    public int y() {
        return y;
    }

    public int z() {
        return z;
    }

    public int chunkX() {
        return x >> 4;
    }

    public int chunkZ() {
        return z >> 4;
    }

    public UUID owner() {
        return owner;
    }

    public long placedAt() {
        return placedAt;
    }

    public String tierId() {
        return tierId;
    }

    /** Resolved tier, or null when its tier was removed from the configuration. */
    public GenTier tier() {
        return tier;
    }

    void setTier(GenTier tier) {
        this.tier = tier;
        this.tierId = tier.id();
    }

    /** Re-resolves the tier after a reload. */
    void resolve(GenRegistry registry) {
        this.tier = registry.get(tierId);
    }

    public boolean corrupted() {
        return corrupted;
    }

    void setCorrupted(boolean corrupted) {
        this.corrupted = corrupted;
    }

    /** Internal upgrade level inside the current tier. */
    public int level() {
        return level;
    }

    void setLevel(int level) {
        this.level = Math.max(0, level);
    }

    public GenMode mode() {
        return mode;
    }

    void setMode(GenMode mode) {
        this.mode = mode == null ? GenMode.AUTO : mode;
    }

    public Map<String, Long> stored() {
        return stored;
    }

    public long storedTotal() {
        long sum = 0;
        for (long amount : stored.values()) {
            sum += amount;
        }
        return sum;
    }

    public long nextAt() {
        return nextAt;
    }

    public void setNextAt(long nextAt) {
        this.nextAt = nextAt;
    }

    public Item lastDrop() {
        return lastDrop;
    }

    public void setLastDrop(Item lastDrop) {
        this.lastDrop = lastDrop;
    }

    public World bukkitWorld() {
        return Bukkit.getWorld(world);
    }

    public Location location() {
        World w = bukkitWorld();
        return w == null ? null : new Location(w, x, y, z);
    }

    public Block block() {
        World w = bukkitWorld();
        return w == null ? null : w.getBlockAt(x, y, z);
    }

    public boolean loaded() {
        World w = bukkitWorld();
        return w != null && w.isChunkLoaded(chunkX(), chunkZ());
    }
}
