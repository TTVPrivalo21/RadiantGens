package dev.privalo.gens.gen;

import dev.privalo.gens.RadiantGens;
import dev.privalo.gens.data.GenRecord;
import dev.privalo.gens.data.PlayerData;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.permissions.PermissionAttachmentInfo;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * In-memory index of every placed generator (by id, owner and chunk) plus the change log flushed by
 * {@link dev.privalo.gens.data.DataManager}. Only generators in loaded chunks are "active" and ticked.
 *
 * <p>Each chunk also stores a compact copy of its generators in its PersistentDataContainer, so a generator
 * whose database row was lost (crash between place and save, deleted file) is restored the next time its
 * chunk loads.</p>
 */
public final class GeneratorManager {

    /** Pending storage changes (snapshots) taken on the main thread. */
    public record Changes(List<GenRecord> changed, List<String> removed) {
    }

    private final RadiantGens plugin;
    private final Map<String, Generator> byId = new HashMap<>();
    private final Map<UUID, List<Generator>> byOwner = new HashMap<>();
    private final Map<String, Map<Long, List<Generator>>> byChunk = new HashMap<>();
    private final List<Generator> active = new ArrayList<>();
    private final Set<Generator> activeSet = new HashSet<>();
    private final Set<String> changed = new LinkedHashSet<>();
    private final Set<String> removed = new LinkedHashSet<>();
    private Map<UUID, Integer> topPositions = Map.of();
    private List<Map.Entry<UUID, Double>> top = List.of();

    public GeneratorManager(RadiantGens plugin) {
        this.plugin = plugin;
    }

    public void load(List<GenRecord> records) {
        byId.clear();
        byOwner.clear();
        byChunk.clear();
        active.clear();
        activeSet.clear();
        int missing = 0;
        for (GenRecord record : records) {
            Generator gen = Generator.of(record, plugin.registry());
            if (gen.tier() == null) {
                missing++;
            }
            index(gen);
        }
        for (World world : Bukkit.getWorlds()) {
            for (Chunk chunk : world.getLoadedChunks()) {
                chunkLoaded(chunk);
            }
        }
        if (missing > 0) {
            plugin.getLogger().warning(missing + " generador(es) usan un tier que ya no existe; quedan inactivos hasta que vuelva.");
        }
        plugin.getLogger().info(byId.size() + " generadores cargados (" + active.size() + " activos).");
        recomputeTop();
    }

    /** After /gens admin reload: tiers may have changed. */
    public void resolveTiers() {
        for (Generator gen : byId.values()) {
            gen.resolve(plugin.registry());
        }
    }

    private void index(Generator gen) {
        byId.put(gen.id(), gen);
        byOwner.computeIfAbsent(gen.owner(), k -> new ArrayList<>()).add(gen);
        byChunk.computeIfAbsent(gen.world(), k -> new HashMap<>())
                .computeIfAbsent(chunkKey(gen.chunkX(), gen.chunkZ()), k -> new ArrayList<>()).add(gen);
    }

    private void unindex(Generator gen) {
        byId.remove(gen.id());
        List<Generator> owned = byOwner.get(gen.owner());
        if (owned != null) {
            owned.remove(gen);
            if (owned.isEmpty()) {
                byOwner.remove(gen.owner());
            }
        }
        Map<Long, List<Generator>> chunks = byChunk.get(gen.world());
        if (chunks != null) {
            long key = chunkKey(gen.chunkX(), gen.chunkZ());
            List<Generator> list = chunks.get(key);
            if (list != null) {
                list.remove(gen);
                if (list.isEmpty()) {
                    chunks.remove(key);
                }
            }
        }
        deactivate(gen);
    }

    private void activate(Generator gen) {
        if (activeSet.add(gen)) {
            active.add(gen);
        }
    }

    private void deactivate(Generator gen) {
        if (activeSet.remove(gen)) {
            active.remove(gen);
        }
        gen.setLastDrop(null);
    }

    public static long chunkKey(int cx, int cz) {
        return ((long) cx << 32) | (cz & 0xFFFFFFFFL);
    }

    // ── queries ──

    public Generator at(Block block) {
        return byId.get(GenRecord.id(block.getWorld().getName(), block.getX(), block.getY(), block.getZ()));
    }

    public Collection<Generator> all() {
        return Collections.unmodifiableCollection(byId.values());
    }

    public List<Generator> active() {
        return active;
    }

    public List<Generator> owned(UUID owner) {
        return byOwner.getOrDefault(owner, List.of());
    }

    public int count(UUID owner) {
        return owned(owner).size();
    }

    public int corrupted(UUID owner) {
        int count = 0;
        for (Generator gen : owned(owner)) {
            if (gen.corrupted()) {
                count++;
            }
        }
        return count;
    }

    public List<Generator> inChunk(Chunk chunk) {
        Map<Long, List<Generator>> chunks = byChunk.get(chunk.getWorld().getName());
        if (chunks == null) {
            return List.of();
        }
        return chunks.getOrDefault(chunkKey(chunk.getX(), chunk.getZ()), List.of());
    }

    /** slots.default + highest radiantgens.slots.&lt;n&gt; permission + extra slots bought/given. */
    public int maxSlots(Player player) {
        int base = plugin.getConfig().getInt("slots.default", 15);
        int perm = 0;
        for (PermissionAttachmentInfo info : player.getEffectivePermissions()) {
            String node = info.getPermission();
            if (info.getValue() && node.startsWith("radiantgens.slots.")) {
                try {
                    perm = Math.max(perm, Integer.parseInt(node.substring("radiantgens.slots.".length())));
                } catch (NumberFormatException ex) {
                    plugin.getLogger().fine("Permiso de slots inválido: " + node);
                }
            }
        }
        PlayerData data = plugin.data().get(player);
        int total = Math.max(base, perm) + data.extraSlots();
        return Math.min(total, plugin.getConfig().getInt("slots.hard-cap", 500));
    }

    // ── changes ──

    public Generator place(Player owner, Block block, GenTier tier, int level) {
        Generator gen = new Generator(block.getWorld().getName(), block.getX(), block.getY(), block.getZ(),
                owner.getUniqueId(), tier.id(), tier, false, System.currentTimeMillis());
        gen.setLevel(Math.min(level, maxLevel()));
        gen.setNextAt(System.currentTimeMillis() + interval(gen));
        index(gen);
        activate(gen);
        touch(gen);
        writeChunkIndex(block.getChunk());
        plugin.data().get(owner).unlockTier(tier.number());
        return gen;
    }

    public void remove(Generator gen) {
        unindex(gen);
        changed.remove(gen.id());
        removed.add(gen.id());
        World world = gen.bukkitWorld();
        if (world != null) {
            // loads the chunk if needed: its PDC copy must forget the generator or it would be restored later
            writeChunkIndex(world.getChunkAt(gen.chunkX(), gen.chunkZ()));
        }
    }

    public void setTier(Generator gen, GenTier tier) {
        gen.setTier(tier);
        if (plugin.getConfig().getBoolean("generators.levels.reset-on-tier-upgrade", true)) {
            gen.setLevel(0);
        }
        touch(gen);
        Block block = gen.block();
        if (block != null && gen.loaded()) {
            block.setType(tier.block(), false);
            writeChunkIndex(block.getChunk());
        }
        PlayerData data = plugin.data().get(gen.owner());
        if (data != null) {
            data.unlockTier(tier.number());
        }
    }

    // ── internal levels / delivery modes ──

    public int maxLevel() {
        return Math.max(0, plugin.getConfig().getInt("generators.levels.max", 10));
    }

    /** Money to go from the generator's level to the next one (price × cost-multiplier × growth^level). */
    public double levelCost(Generator gen) {
        GenTier tier = gen.tier();
        if (tier == null) {
            return 0;
        }
        double base = tier.price() * plugin.getConfig().getDouble("generators.levels.cost-multiplier", 0.2);
        return Math.round(base * Math.pow(plugin.getConfig().getDouble("generators.levels.cost-growth", 1.4), gen.level()) * 100.0) / 100.0;
    }

    /** Production speed factor of a level (1 + level × speed-per-level). */
    public double levelSpeed(int level) {
        return 1 + level * plugin.getConfig().getDouble("generators.levels.speed-per-level", 0.05);
    }

    /** Effective interval of a generator (tier interval ÷ level speed), without event effects. */
    public long interval(Generator gen) {
        GenTier tier = gen.tier();
        return tier == null ? 0 : Math.max(250, (long) (tier.intervalMs() / levelSpeed(gen.level())));
    }

    public void setLevel(Generator gen, int level) {
        gen.setLevel(Math.min(level, maxLevel()));
        touch(gen);
    }

    public void setMode(Generator gen, GenMode mode) {
        gen.setMode(mode);
        gen.setLastDrop(null);
        touch(gen);
    }

    /** True while this exact object is still the registered generator at its position (anti-dupe check). */
    public boolean valid(Generator gen) {
        return gen != null && byId.get(gen.id()) == gen;
    }

    public void setCorrupted(Generator gen, boolean corrupted) {
        if (gen.corrupted() != corrupted) {
            gen.setCorrupted(corrupted);
            if (!corrupted) {
                gen.setNextAt(System.currentTimeMillis() + interval(gen));
            }
            touch(gen);
        }
    }

    public void store(Generator gen, String dropKey, long amount) {
        gen.stored().merge(dropKey, amount, Long::sum);
        touch(gen);
    }

    public void clearStored(Generator gen) {
        if (!gen.stored().isEmpty()) {
            gen.stored().clear();
            touch(gen);
        }
    }

    /** Marks a generator for the next save. */
    public void touch(Generator gen) {
        removed.remove(gen.id());
        changed.add(gen.id());
    }

    public Changes drainChanges() {
        List<GenRecord> records = new ArrayList<>();
        for (String id : changed) {
            Generator gen = byId.get(id);
            if (gen != null) {
                records.add(gen.record());
            }
        }
        List<String> gone = new ArrayList<>(removed);
        changed.clear();
        removed.clear();
        return new Changes(records, gone);
    }

    /** Puts back changes whose save failed, unless something newer happened meanwhile. */
    public void requeue(Changes changes) {
        for (GenRecord record : changes.changed()) {
            if (byId.containsKey(record.id()) && !removed.contains(record.id())) {
                changed.add(record.id());
            }
        }
        for (String id : changes.removed()) {
            if (!byId.containsKey(id)) {
                removed.add(id);
            }
        }
    }

    // ── chunks ──

    public void chunkLoaded(Chunk chunk) {
        restoreFromChunk(chunk);
        for (Generator gen : inChunk(chunk)) {
            activate(gen);
        }
    }

    public void chunkUnloaded(Chunk chunk) {
        for (Generator gen : inChunk(chunk)) {
            deactivate(gen);
        }
    }

    /** "x,y,z|tier|owner;..." copy of the chunk's generators in its PDC. */
    private void writeChunkIndex(Chunk chunk) {
        List<Generator> gens = inChunk(chunk);
        if (gens.isEmpty()) {
            chunk.getPersistentDataContainer().remove(plugin.keys().chunkIndex);
            return;
        }
        StringBuilder out = new StringBuilder();
        for (Generator gen : gens) {
            if (!out.isEmpty()) {
                out.append(';');
            }
            out.append(gen.x()).append(',').append(gen.y()).append(',').append(gen.z())
                    .append('|').append(gen.tierId()).append('|').append(gen.owner());
        }
        chunk.getPersistentDataContainer().set(plugin.keys().chunkIndex, PersistentDataType.STRING, out.toString());
    }

    /** Restores generators present in the chunk PDC but missing from storage (block must still match). */
    private void restoreFromChunk(Chunk chunk) {
        String index = chunk.getPersistentDataContainer().get(plugin.keys().chunkIndex, PersistentDataType.STRING);
        if (index == null || index.isEmpty() || !plugin.getConfig().getBoolean("generators.restore-from-chunks", true)) {
            return;
        }
        int restored = 0;
        boolean stale = false;
        for (String entry : index.split(";")) {
            String[] parts = entry.split("\\|");
            if (parts.length != 3) {
                stale = true;
                continue;
            }
            String[] xyz = parts[0].split(",");
            try {
                int x = Integer.parseInt(xyz[0]);
                int y = Integer.parseInt(xyz[1]);
                int z = Integer.parseInt(xyz[2]);
                String id = GenRecord.id(chunk.getWorld().getName(), x, y, z);
                if (byId.containsKey(id) || removed.contains(id)) {
                    continue;
                }
                GenTier tier = plugin.registry().get(parts[1]);
                Block block = chunk.getWorld().getBlockAt(x, y, z);
                if (tier == null || block.getType() != tier.block()) {
                    stale = true;
                    continue;
                }
                Generator gen = new Generator(chunk.getWorld().getName(), x, y, z, UUID.fromString(parts[2]), tier.id(), tier,
                        false, System.currentTimeMillis());
                index(gen);
                touch(gen);
                restored++;
            } catch (RuntimeException ex) {
                stale = true;
            }
        }
        if (stale) {
            writeChunkIndex(chunk);
        }
        if (restored > 0) {
            plugin.getLogger().info(restored + " generador(es) restaurado(s) desde el chunk " + chunk.getX() + "," + chunk.getZ()
                    + " de " + chunk.getWorld().getName() + ".");
        }
    }

    // ── top ──

    /** Ranks owners by the sum of their generators' tier numbers (recomputed periodically). */
    public void recomputeTop() {
        Map<UUID, Double> power = new HashMap<>();
        for (Generator gen : byId.values()) {
            GenTier tier = gen.tier();
            if (tier != null) {
                power.merge(gen.owner(), (double) tier.number(), Double::sum);
            }
        }
        List<Map.Entry<UUID, Double>> list = new ArrayList<>(power.entrySet());
        list.sort((a, b) -> Double.compare(b.getValue(), a.getValue()));
        Map<UUID, Integer> positions = new LinkedHashMap<>();
        for (int i = 0; i < list.size(); i++) {
            positions.put(list.get(i).getKey(), i + 1);
        }
        top = List.copyOf(list);
        topPositions = positions;
    }

    public List<Map.Entry<UUID, Double>> top() {
        return top;
    }

    /** 1-based position, or 0 when the player owns no generator. */
    public int topPosition(UUID uuid) {
        return topPositions.getOrDefault(uuid, 0);
    }

    /** Removes every generator of a player (admin); blocks in loaded chunks become air. */
    public int clear(UUID owner) {
        List<Generator> owned = new ArrayList<>(owned(owner));
        for (Generator gen : owned) {
            Block block = gen.block();
            if (block != null) {
                block.setType(org.bukkit.Material.AIR, false);
            }
            remove(gen);
        }
        return owned.size();
    }
}
