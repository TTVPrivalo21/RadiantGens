package dev.privalo.gens.gen;

import dev.privalo.gens.RadiantGens;
import dev.privalo.gens.data.PlayerData;
import dev.privalo.gens.data.Setting;
import dev.privalo.gens.util.Fx;
import dev.privalo.gens.util.Text;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.Container;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

/**
 * The generation loop. Every generators.tick-interval ticks it walks the active generators (only loaded
 * chunks) from a rotating cursor, with a hard budget per run, so thousands of generators never cause a
 * spike: what does not fit in one run is simply handled in the next one.
 *
 * <p>Generators in STORAGE mode always use their virtual buffer and GROUND mode always drops; AUTO uses the
 * chain below.</p>
 *
 * <p>Delivery, in order: owner auto-sell (money, no item) → adjacent container → virtual buffer (VIRTUAL
 * mode or when the generator's previous item entity is full and stacking is capped) → one stacked item
 * entity per generator that is reused while it still has room, so the world is never flooded with items.</p>
 */
public final class GenerationTask {

    private static final BlockFace[] FACES = {BlockFace.DOWN, BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST,
            BlockFace.WEST, BlockFace.UP};

    private final RadiantGens plugin;
    private BukkitTask task;
    private BukkitTask particles;
    private BukkitTask topTask;
    private int cursor;

    // cached config (reloaded with /gens admin reload)
    private boolean ownerOnline;
    private int budget;
    private boolean virtualMode;
    private boolean containers;
    private int virtualCapacity;
    private boolean corruptionEnabled;
    private double corruptionChance;
    private int corruptionMinTier;
    private String corruptionParticle;

    public GenerationTask(RadiantGens plugin) {
        this.plugin = plugin;
    }

    public void start() {
        stop();
        ConfigurationSection c = plugin.getConfig();
        ownerOnline = c.getBoolean("generators.require-owner-online", false);
        budget = Math.max(50, c.getInt("generators.max-per-run", 2500));
        virtualMode = c.getString("generators.delivery.mode", "DROP").equalsIgnoreCase("VIRTUAL");
        containers = c.getBoolean("generators.delivery.adjacent-containers", true);
        virtualCapacity = Math.max(64, c.getInt("generators.delivery.virtual-capacity", 2304));
        corruptionEnabled = c.getBoolean("corruption.enabled", true);
        corruptionChance = Math.max(0, c.getDouble("corruption.chance", 0.0008));
        corruptionMinTier = c.getInt("corruption.min-tier", 3);
        corruptionParticle = c.getString("corruption.particle", "LARGE_SMOKE");
        long interval = Math.max(1, c.getInt("generators.tick-interval", 5));
        task = Bukkit.getScheduler().runTaskTimer(plugin, this::run, interval, interval);
        particles = Bukkit.getScheduler().runTaskTimer(plugin, this::corruptionParticles, 40L, 40L);
        topTask = Bukkit.getScheduler().runTaskTimer(plugin, () -> plugin.generators().recomputeTop(), 1200L, 1200L);
    }

    public void stop() {
        for (BukkitTask t : new BukkitTask[]{task, particles, topTask}) {
            if (t != null) {
                t.cancel();
            }
        }
        task = null;
        particles = null;
        topTask = null;
    }

    private void run() {
        List<Generator> active = plugin.generators().active();
        int size = active.size();
        if (size == 0) {
            return;
        }
        long now = System.currentTimeMillis();
        double speed = plugin.events().speedMultiplier();
        int processed = 0;
        int checked = 0;
        if (cursor >= size) {
            cursor = 0;
        }
        while (checked < size && processed < budget) {
            Generator gen = active.get(cursor);
            cursor = cursor + 1 >= size ? 0 : cursor + 1;
            checked++;
            GenTier tier = gen.tier();
            if (tier == null || gen.corrupted() || now < gen.nextAt()) {
                continue;
            }
            Player owner = Bukkit.getPlayer(gen.owner());
            if (ownerOnline && owner == null) {
                gen.setNextAt(now + plugin.generators().interval(gen));
                continue;
            }
            gen.setNextAt(now + (long) (plugin.generators().interval(gen) / speed));
            processed++;
            if (corrupt(gen, tier, owner)) {
                continue;
            }
            generate(gen, tier, owner);
            // the active list may have changed if delivery broke something; keep the cursor in range
            size = active.size();
            if (size == 0) {
                return;
            }
        }
    }

    private boolean corrupt(Generator gen, GenTier tier, Player owner) {
        if (!corruptionEnabled || corruptionChance <= 0 || tier.number() < corruptionMinTier
                || ThreadLocalRandom.current().nextDouble() >= corruptionChance) {
            return false;
        }
        plugin.generators().setCorrupted(gen, true);
        if (owner != null) {
            PlayerData data = plugin.data().get(owner);
            if (data.setting(Setting.CORRUPTION_ALERTS)) {
                plugin.msg().send(owner, "gen-corrupted", "tier", tier.name(), "x", String.valueOf(gen.x()),
                        "y", String.valueOf(gen.y()), "z", String.valueOf(gen.z()), "world", gen.world());
                if (data.setting(Setting.SOUNDS)) {
                    Fx.sound(owner, plugin.getConfig().getString("sounds.corrupted", ""));
                }
            }
        }
        return true;
    }

    private void generate(Generator gen, GenTier base, Player owner) {
        GenTier tier = base;
        if (plugin.events().mixedUp()) {
            tier = plugin.registry().random();
        } else if (plugin.events().upgradeSteps() > 0) {
            tier = plugin.registry().above(base, plugin.events().upgradeSteps());
        }
        GenDrop drop = tier.roll();
        if (!drop.commands().isEmpty()) {
            runCommands(gen, drop, owner);
        }
        if (!drop.hasItem()) {
            return;
        }
        int amount = Math.max(1, (int) Math.round(drop.rollAmount() * plugin.events().dropMultiplier()));
        deliver(gen, drop, amount, owner);
    }

    private void runCommands(Generator gen, GenDrop drop, Player owner) {
        if (owner == null && !drop.runOffline()) {
            return;
        }
        String name = owner != null ? owner.getName() : Bukkit.getOfflinePlayer(gen.owner()).getName();
        if (name == null) {
            return;
        }
        for (String command : drop.commands()) {
            String line = command.replace("%player%", name).replace("%uuid%", gen.owner().toString())
                    .replace("%x%", String.valueOf(gen.x())).replace("%y%", String.valueOf(gen.y()))
                    .replace("%z%", String.valueOf(gen.z())).replace("%world%", gen.world());
            Bukkit.dispatchCommand(Bukkit.getConsoleSender(), line.startsWith("/") ? line.substring(1) : line);
        }
        if (owner != null && !drop.message().isEmpty()) {
            plugin.msg().sendTemplate(owner, drop.message(), "player", owner.getName());
        }
    }

    /** Delivers {@code amount} items of a drop following the delivery chain. */
    public void deliver(Generator gen, GenDrop drop, int amount, Player owner) {
        if (gen.mode() == GenMode.STORAGE) {
            storeVirtual(gen, drop, amount);
            return;
        }
        if (gen.mode() == GenMode.GROUND) {
            Block block = gen.block();
            if (block != null) {
                drop(gen, block, drop, amount);
            }
            return;
        }
        if (owner != null && plugin.getConfig().getBoolean("auto-sell.generators", true)
                && plugin.data().get(owner).setting(Setting.AUTO_SELL) && owner.hasPermission("radiantgens.autosell")
                && plugin.vault().available()) {
            double money = drop.value() * amount * plugin.sell().totalMultiplier(owner);
            if (money > 0) {
                plugin.sell().queue(owner.getUniqueId(), money, amount);
                return;
            }
        }
        Block block = gen.block();
        if (block == null) {
            return;
        }
        int left = amount;
        if (containers) {
            left = intoContainers(block, drop, left);
        }
        if (left <= 0) {
            return;
        }
        if (virtualMode) {
            storeVirtual(gen, drop, left);
            return;
        }
        drop(gen, block, drop, left);
    }

    private int intoContainers(Block block, GenDrop drop, int amount) {
        int left = amount;
        for (BlockFace face : FACES) {
            Block side = block.getRelative(face);
            if (!side.getType().name().endsWith("CHEST") && !side.getType().name().endsWith("BARREL")
                    && !side.getType().name().endsWith("HOPPER") && !side.getType().name().endsWith("SHULKER_BOX")) {
                continue;
            }
            if (!(side.getState(false) instanceof Container container)) {
                continue;
            }
            ItemStack stack = drop.item();
            while (left > 0) {
                stack.setAmount(Math.min(left, stack.getMaxStackSize()));
                int offered = stack.getAmount();
                Map<Integer, ItemStack> rest = container.getInventory().addItem(stack.clone());
                int notFit = rest.values().stream().mapToInt(ItemStack::getAmount).sum();
                left -= offered - notFit;
                if (notFit > 0) {
                    break;
                }
            }
            if (left <= 0) {
                return 0;
            }
        }
        return left;
    }

    private void storeVirtual(Generator gen, GenDrop drop, int amount) {
        long room = virtualCapacity - gen.storedTotal();
        if (room <= 0) {
            return;
        }
        plugin.generators().store(gen, drop.key(), Math.min(room, amount));
    }

    /** Adds to the generator's last item entity when similar and with room; spawns a new stack otherwise. */
    private void drop(Generator gen, Block block, GenDrop drop, int amount) {
        ItemStack template = drop.item();
        int max = template.getMaxStackSize();
        int left = amount;
        Item last = gen.lastDrop();
        if (last != null && last.isValid() && !last.isDead() && last.getItemStack().isSimilar(template)) {
            ItemStack current = last.getItemStack();
            int room = max - current.getAmount();
            if (room > 0) {
                int add = Math.min(room, left);
                current.setAmount(current.getAmount() + add);
                last.setItemStack(current);
                left -= add;
            }
        }
        if (left <= 0) {
            return;
        }
        if (last != null && last.isValid() && !last.isDead() && plugin.getConfig().getBoolean("generators.delivery.cap-entities", true)) {
            // the generator already has a full item entity: keep the rest virtually instead of spawning more
            storeVirtual(gen, drop, left);
            return;
        }
        World world = block.getWorld();
        Location at = block.getLocation().add(0.5, 1.05, 0.5);
        while (left > 0) {
            ItemStack stack = template.clone();
            stack.setAmount(Math.min(max, left));
            left -= stack.getAmount();
            Item item = world.dropItem(at, stack, entity -> {
                entity.setVelocity(new Vector(0, 0, 0));
                entity.setCanMobPickup(false);
                entity.getPersistentDataContainer().set(plugin.keys().dropOwner,
                        org.bukkit.persistence.PersistentDataType.STRING, gen.owner().toString());
            });
            gen.setLastDrop(item);
        }
    }

    private void corruptionParticles() {
        if (!corruptionEnabled || corruptionParticle.isBlank()) {
            return;
        }
        Particle particle;
        try {
            particle = Particle.valueOf(corruptionParticle.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            return;
        }
        if (particle.getDataType() != Void.class) {
            return;
        }
        for (Generator gen : plugin.generators().active()) {
            if (!gen.corrupted()) {
                continue;
            }
            World world = gen.bukkitWorld();
            if (world != null) {
                world.spawnParticle(particle, gen.x() + 0.5, gen.y() + 1.1, gen.z() + 0.5, 4, 0.25, 0.15, 0.25, 0.01);
            }
        }
    }

    /** Text for the corruption state used by menus. */
    public static String state(RadiantGens plugin, Generator gen) {
        return plugin.guiText(gen.corrupted() ? "states.corrupted" : (gen.tier() == null ? "states.missing" : "states.active"));
    }

    /** Money needed to repair a corrupted generator of this tier. */
    public static double repairCost(RadiantGens plugin, GenTier tier) {
        if (tier.repairCost() >= 0) {
            return tier.repairCost();
        }
        return Math.round(tier.price() * plugin.getConfig().getDouble("corruption.repair-cost-multiplier", 0.25) * 100.0) / 100.0;
    }

    /** "1.2K" style text of a money amount (with the Vault format when configured). */
    public static String money(RadiantGens plugin, double amount) {
        return plugin.getConfig().getBoolean("economy.use-vault-format", false) && plugin.vault().available()
                ? plugin.vault().format(amount) : plugin.getConfig().getString("economy.symbol", "$") + Text.compact(amount);
    }
}
