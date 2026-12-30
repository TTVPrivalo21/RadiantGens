package dev.privalo.gens.hook;

import dev.privalo.gens.RadiantGens;
import org.bukkit.Bukkit;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.block.BlockBreakEvent;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * One place for every protection question: WorldGuard regions, RadiantClaims claims and (optionally) any
 * other protection plugin through a simulated {@link BlockBreakEvent}. While that probe event is being
 * fired, {@link #probing(Player)} is true so RadiantGens' own listeners ignore it.
 */
public final class Protection {

    private final RadiantGens plugin;
    private final WorldGuardHook worldGuard = new WorldGuardHook();
    private final ClaimsHook claims = new ClaimsHook();
    private final Set<UUID> probing = new HashSet<>();

    public Protection(RadiantGens plugin) {
        this.plugin = plugin;
    }

    public void setup() {
        if (plugin.getConfig().getBoolean("hooks.worldguard", true)) {
            worldGuard.setup(plugin.getLogger());
        }
        if (plugin.getConfig().getBoolean("hooks.radiantclaims", true)) {
            claims.setup(plugin.getLogger());
        }
    }

    public boolean worldGuard() {
        return worldGuard.available();
    }

    public boolean claims() {
        return claims.available();
    }

    /** Placing a generator / using a sellwand on a container. */
    public boolean canBuild(Player player, Block block) {
        if (player.hasPermission("radiantgens.bypass.protection")) {
            return true;
        }
        return worldGuard.canBuild(player, block.getLocation()) && claims.canBuild(player, block.getLocation());
    }

    /** Breaking an extra block (area harvest): hooks plus the optional simulated break event. */
    public boolean canBreak(Player player, Block block) {
        if (!canBuild(player, block)) {
            return false;
        }
        if (!plugin.getConfig().getBoolean("hooks.simulate-break-event", false) || player.hasPermission("radiantgens.bypass.protection")) {
            return true;
        }
        BlockBreakEvent probe = new BlockBreakEvent(block, player);
        probe.setDropItems(false);
        probing.add(player.getUniqueId());
        try {
            Bukkit.getPluginManager().callEvent(probe);
        } finally {
            probing.remove(player.getUniqueId());
        }
        return !probe.isCancelled();
    }

    /** True while a simulated break event for this player is being dispatched. */
    public boolean probing(Player player) {
        return probing.contains(player.getUniqueId());
    }
}
