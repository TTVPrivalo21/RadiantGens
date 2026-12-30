package dev.privalo.gens.hoe;

import dev.privalo.gens.RadiantGens;
import org.bukkit.Chunk;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockGrowEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.block.BlockSpreadEvent;
import org.bukkit.persistence.PersistentDataType;

import java.util.Arrays;
import java.util.Set;

/**
 * Remembers the crops that drop themselves (pumpkins, melons, sugar cane, bamboo, cactus) when a player places
 * them, so placing and harvesting the same block gives nothing extra. Stored in the chunk, so it survives restarts;
 * a crop that grows on the spot is a new one and counts again.
 */
public final class PlacedCrops implements Listener {

    private static final Set<Material> TRACKED = Set.of(Material.PUMPKIN, Material.MELON, Material.SUGAR_CANE,
            Material.BAMBOO, Material.CACTUS);
    /** Per chunk; the oldest are forgotten first. */
    private static final int MAX_PER_CHUNK = 4096;

    private final RadiantGens plugin;

    public PlacedCrops(RadiantGens plugin) {
        this.plugin = plugin;
    }

    private int[] read(Chunk chunk) {
        int[] stored = chunk.getPersistentDataContainer().get(plugin.keys().placedCrops, PersistentDataType.INTEGER_ARRAY);
        return stored == null ? new int[0] : stored;
    }

    private void write(Chunk chunk, int[] positions) {
        if (positions.length == 0) {
            chunk.getPersistentDataContainer().remove(plugin.keys().placedCrops);
        } else {
            chunk.getPersistentDataContainer().set(plugin.keys().placedCrops, PersistentDataType.INTEGER_ARRAY, positions);
        }
    }

    private static int pack(Block block) {
        return (block.getX() & 15) | (block.getZ() & 15) << 4 | (block.getY() + 2048) << 8;
    }

    private static int indexOf(int[] positions, int value) {
        for (int i = 0; i < positions.length; i++) {
            if (positions[i] == value) {
                return i;
            }
        }
        return -1;
    }

    private void add(Block block) {
        int[] positions = read(block.getChunk());
        int value = pack(block);
        if (indexOf(positions, value) >= 0) {
            return;
        }
        int from = Math.max(0, positions.length - MAX_PER_CHUNK + 1);
        int[] next = Arrays.copyOfRange(positions, from, positions.length + 1);
        next[next.length - 1] = value;
        write(block.getChunk(), next);
    }

    /** True when a player placed this block; it is forgotten, because the block is about to go. */
    public boolean consume(Block block) {
        int[] positions = read(block.getChunk());
        int index = indexOf(positions, pack(block));
        if (index < 0) {
            return false;
        }
        int[] next = new int[positions.length - 1];
        System.arraycopy(positions, 0, next, 0, index);
        System.arraycopy(positions, index + 1, next, index, next.length - index);
        write(block.getChunk(), next);
        return true;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent event) {
        if (TRACKED.contains(event.getBlockPlaced().getType())) {
            add(event.getBlockPlaced());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        // the protection check of the hoe fires a pretend break: nothing is broken yet
        if (TRACKED.contains(event.getBlock().getType()) && !plugin.protection().probing(event.getPlayer())) {
            consume(event.getBlock());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onGrow(BlockGrowEvent event) {
        if (TRACKED.contains(event.getNewState().getType())) {
            consume(event.getBlock());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onSpread(BlockSpreadEvent event) {
        if (TRACKED.contains(event.getNewState().getType())) {
            consume(event.getBlock());
        }
    }
}
