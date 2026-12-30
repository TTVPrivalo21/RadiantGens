package dev.privalo.gens.gen;

import dev.privalo.gens.RadiantGens;
import dev.privalo.gens.data.PlayerData;
import dev.privalo.gens.data.Setting;
import dev.privalo.gens.gui.GeneratorMenu;
import dev.privalo.gens.util.Fx;
import dev.privalo.gens.util.Inventories;
import org.bukkit.Bukkit;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockBurnEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockFadeEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.event.world.ChunkUnloadEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * World side of generators: placing (slots, worlds, WorldGuard/RadiantClaims, internal level kept in the item),
 * picking up (anti-dupe via GenActions), right-click to open the generator menu (sneak action configurable), protection against explosions, pistons, fire and fading, chunk
 * activation, and the starter generators on first join.
 */
public final class GeneratorListener implements Listener {

    private static final long INTERACT_COOLDOWN_MS = 250;

    private final RadiantGens plugin;
    private final Map<UUID, Long> lastInteract = new HashMap<>();

    public GeneratorListener(RadiantGens plugin) {
        this.plugin = plugin;
    }

    private boolean disabledWorld(Block block) {
        List<String> worlds = plugin.getConfig().getStringList("generators.disabled-worlds");
        for (String world : worlds) {
            if (world.equalsIgnoreCase(block.getWorld().getName())) {
                return true;
            }
        }
        return false;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent event) {
        GenTier tier = plugin.registry().tierOf(event.getItemInHand());
        if (tier == null) {
            return;
        }
        Player player = event.getPlayer();
        Block block = event.getBlockPlaced();
        if (!player.hasPermission("radiantgens.use")) {
            event.setCancelled(true);
            plugin.msg().send(player, "no-permission");
            return;
        }
        if (disabledWorld(block)) {
            event.setCancelled(true);
            plugin.msg().send(player, "gen-disabled-world");
            return;
        }
        if (!plugin.protection().canBuild(player, block)) {
            event.setCancelled(true);
            plugin.msg().send(player, "protected-area");
            return;
        }
        int used = plugin.generators().count(player.getUniqueId());
        int max = plugin.generators().maxSlots(player);
        if (used >= max && !player.hasPermission("radiantgens.bypass.slots")) {
            event.setCancelled(true);
            plugin.msg().send(player, "gen-slots-full", "used", String.valueOf(used), "max", String.valueOf(max));
            return;
        }
        if (block.getType() != tier.block()) {
            block.setType(tier.block(), false);
        }
        plugin.generators().place(player, block, tier, plugin.registry().levelOf(event.getItemInHand()));
        plugin.msg().send(player, "gen-placed", "tier", tier.name(), "used", String.valueOf(used + 1), "max", String.valueOf(max));
        if (plugin.data().get(player).setting(Setting.SOUNDS)) {
            Fx.sound(player, block.getLocation(), plugin.getConfig().getString("sounds.place", ""));
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        Generator gen = plugin.generators().at(event.getBlock());
        if (gen == null || plugin.protection().probing(event.getPlayer())) {
            return;
        }
        // the block is always handled by GenActions.pickup (unregister first, then remove the block, then give)
        event.setCancelled(true);
        plugin.actions().pickup(event.getPlayer(), gen);
    }

    /**
     * Right-click: opens the generator's own menu (owner/admin manage it; others get a read-only view when
     * generators.interact.others-can-view). Sneak + right-click runs generators.interact.sneak-action
     * (MENU, UPGRADE, LEVEL, COLLECT or NONE). Corrupted generators are repaired straight away when
     * corruption.repair-on-interact is true; otherwise the menu shows the corrupted state and the repair button.
     */
    @EventHandler(priority = EventPriority.HIGH)
    public void onInteract(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK || event.getHand() != EquipmentSlot.HAND || event.getClickedBlock() == null) {
            return;
        }
        Generator gen = plugin.generators().at(event.getClickedBlock());
        if (gen == null) {
            return;
        }
        Player player = event.getPlayer();
        ItemStack hand = event.getItem();
        boolean holdingBlock = hand != null && hand.getType().isBlock() && !hand.getType().isAir();
        if (holdingBlock && player.isSneaking() && plugin.registry().tierOf(hand) == null) {
            return;
        }
        if (plugin.sellwands().isWand(hand) || plugin.hoes().isHoe(hand)) {
            return;
        }
        event.setCancelled(true);
        long now = System.currentTimeMillis();
        Long last = lastInteract.get(player.getUniqueId());
        if (last != null && now - last < INTERACT_COOLDOWN_MS) {
            return;
        }
        lastInteract.put(player.getUniqueId(), now);
        boolean manage = plugin.actions().canManage(player, gen);
        if (!manage) {
            if (plugin.getConfig().getBoolean("generators.interact.others-can-view", true)) {
                new GeneratorMenu(plugin, player, gen, null).open();
            } else {
                String owner = Bukkit.getOfflinePlayer(gen.owner()).getName();
                plugin.msg().send(player, "gen-info-other", "owner", owner == null ? "?" : owner,
                        "tier", gen.tier() == null ? gen.tierId() : gen.tier().name());
            }
            return;
        }
        if (gen.corrupted() && plugin.getConfig().getBoolean("corruption.repair-on-interact", false)) {
            plugin.actions().repair(player, gen);
            return;
        }
        if (player.isSneaking() && !gen.corrupted()) {
            String action = plugin.getConfig().getString("generators.interact.sneak-action", "UPGRADE").toUpperCase(Locale.ROOT);
            switch (action) {
                case "UPGRADE" -> {
                    plugin.actions().upgrade(player, gen, false);
                    return;
                }
                case "LEVEL" -> {
                    plugin.actions().upgradeLevel(player, gen);
                    return;
                }
                case "COLLECT" -> {
                    if (plugin.actions().collect(player, gen) <= 0) {
                        plugin.msg().send(player, "gen-nothing-stored");
                    }
                    return;
                }
                case "NONE" -> {
                    return;
                }
                default -> new GeneratorMenu(plugin, player, gen, null).open();
            }
            return;
        }
        new GeneratorMenu(plugin, player, gen, null).open();
    }

    // ── protection of generator blocks ──

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityExplode(EntityExplodeEvent event) {
        event.blockList().removeIf(block -> plugin.generators().at(block) != null);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent event) {
        event.blockList().removeIf(block -> plugin.generators().at(block) != null);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPistonExtend(BlockPistonExtendEvent event) {
        for (Block block : event.getBlocks()) {
            if (plugin.generators().at(block) != null) {
                event.setCancelled(true);
                return;
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPistonRetract(BlockPistonRetractEvent event) {
        for (Block block : event.getBlocks()) {
            if (plugin.generators().at(block) != null) {
                event.setCancelled(true);
                return;
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBurn(BlockBurnEvent event) {
        if (plugin.generators().at(event.getBlock()) != null) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onFade(BlockFadeEvent event) {
        if (plugin.generators().at(event.getBlock()) != null) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityChange(EntityChangeBlockEvent event) {
        if (plugin.generators().at(event.getBlock()) != null) {
            event.setCancelled(true);
        }
    }

    // ── chunks ──

    @EventHandler(priority = EventPriority.MONITOR)
    public void onChunkLoad(ChunkLoadEvent event) {
        plugin.generators().chunkLoaded(event.getChunk());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onChunkUnload(ChunkUnloadEvent event) {
        plugin.generators().chunkUnloaded(event.getChunk());
    }

    // ── starter generators ──

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        PlayerData data = plugin.data().get(player);
        if (data.starterGiven() || !plugin.getConfig().getBoolean("on-join-generators.enabled", true)) {
            return;
        }
        data.setStarterGiven(true);
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!player.isOnline()) {
                data.setStarterGiven(false);
                return;
            }
            int given = 0;
            for (String entry : plugin.getConfig().getStringList("on-join-generators.items")) {
                String[] parts = entry.split(":", 2);
                GenTier tier = plugin.registry().find(parts[0].trim().toLowerCase(Locale.ROOT));
                if (tier == null) {
                    plugin.getLogger().warning("on-join-generators: tier desconocido '" + parts[0] + "'.");
                    continue;
                }
                int amount = 1;
                if (parts.length > 1) {
                    try {
                        amount = Math.max(1, Integer.parseInt(parts[1].trim()));
                    } catch (NumberFormatException ex) {
                        plugin.getLogger().warning("on-join-generators: cantidad inválida en '" + entry + "'.");
                    }
                }
                Inventories.give(player, plugin.registry().item(tier, 1), amount);
                given += amount;
            }
            if (given > 0) {
                plugin.msg().send(player, "starter-given", "amount", String.valueOf(given));
            }
            if (plugin.getConfig().getBoolean("on-join-generators.give-hoe", true)) {
                Inventories.give(player, plugin.hoes().create(player, 1));
            }
        }, 40L);
    }

    public void forget(UUID uuid) {
        lastInteract.remove(uuid);
    }
}
