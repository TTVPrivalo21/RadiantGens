package dev.privalo.gens.gui;

import dev.privalo.gens.RadiantGens;
import dev.privalo.gens.event.EventManager;
import dev.privalo.gens.gen.GenDrop;
import dev.privalo.gens.gen.GenMode;
import dev.privalo.gens.gen.GenTier;
import dev.privalo.gens.gen.GenerationTask;
import dev.privalo.gens.gen.Generator;
import dev.privalo.gens.util.ItemBuilder;
import dev.privalo.gens.util.Text;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * Screen of ONE placed generator (right-click on it, or from "Mis Generadores" / the admin explorer).
 * Header with tier, internal level, owner, coordinates, state and delivery mode; production status with the
 * active event effects; the full drop table (items, enhanced / rare drops and command rewards with chance,
 * amount and value); and the actions: upgrade tier, upgrade level, collect stored drops, switch delivery mode,
 * repair (when corrupted) and pick the generator up (always re-validated, anti-dupe).
 * Players who are neither owner nor admin get a read-only view.
 */
public final class GeneratorMenu extends Menu {

    private static final int[] DROP_SLOTS = {19, 20, 21, 22, 23, 24, 25, 28, 29, 30, 31, 32, 33, 34};

    private final Generator gen;
    private final Runnable back;
    private boolean pickedUp;

    /** @param back reopens the menu this one came from; null = a close button. */
    public GeneratorMenu(RadiantGens plugin, Player viewer, Generator gen, Runnable back) {
        super(plugin, viewer);
        this.gen = gen;
        this.back = back;
    }

    @Override
    protected String titleKey() {
        return "generator";
    }

    @Override
    protected String[] titlePlaceholders() {
        GenTier tier = gen.tier();
        return new String[]{"tier", tier == null ? gen.tierId() : tier.name(), "number", tier == null ? "?" : String.valueOf(tier.number())};
    }

    @Override
    protected int rows() {
        return 6;
    }

    /** Reopens only while the generator still exists (it may have been picked up, cleared or broken meanwhile). */
    @Override
    public void open() {
        if (!plugin.generators().valid(gen)) {
            if (!pickedUp) {
                plugin.msg().send(viewer, "gen-gone");
            }
            if (back != null) {
                back.run();
            } else {
                close();
            }
            return;
        }
        super.open();
    }

    private boolean manager() {
        return plugin.actions().canManage(viewer, gen);
    }

    @Override
    protected void build() {
        GenTier tier = gen.tier();
        boolean manage = manager();
        set(4, header(tier), null);
        set(10, production(tier), null);
        dropTable(tier);
        if (back != null) {
            back(back);
        } else {
            set(49, items().button("close"), click -> close());
        }
        if (!manage) {
            set(40, items().button("generator-read-only"), null);
            return;
        }
        if (tier == null) {
            set(40, items().button("generator-missing-tier", "tier", gen.tierId()), click -> pickup());
            return;
        }
        if (gen.corrupted()) {
            double cost = GenerationTask.repairCost(plugin, tier);
            set(13, items().button("generator-repair", "cost", plugin.money(cost)), click -> confirm(expensive(cost),
                    items().button("generator-repair", "cost", plugin.money(cost)), plugin.guiText("confirm-details.repair")
                            .replace("%cost%", plugin.money(cost)), () -> plugin.actions().repair(viewer, gen)));
        } else {
            set(13, items().button("generator-healthy"), null);
        }
        upgradeTierButton(tier);
        upgradeLevelButton();
        set(14, items().button("generator-collect", plugin.actions().storedLines(gen, plugin.guiText("generator.stored-line")),
                "stored", Text.compact(gen.storedTotal())), click -> {
            if (plugin.actions().collect(viewer, gen) <= 0) {
                plugin.msg().send(viewer, "gen-nothing-stored");
            }
            open();
        });
        modeButton();
        ItemStack pickupIcon = items().button("generator-pickup", "level", String.valueOf(gen.level()));
        set(16, pickupIcon, click -> confirm(asks("pickup"), pickupIcon, plugin.guiText("confirm-details.pickup")
                .replace("%tier%", tier.name()), this::pickup));
    }

    private void pickup() {
        pickedUp = plugin.actions().pickup(viewer, gen);
    }

    private ItemStack header(GenTier tier) {
        String owner = Bukkit.getOfflinePlayer(gen.owner()).getName();
        int max = plugin.generators().maxLevel();
        List<String> lore = items().lines("generator.header-lore",
                "number", tier == null ? "?" : String.valueOf(tier.number()),
                "tiers", String.valueOf(plugin.registry().size()),
                "level", String.valueOf(gen.level()), "max_level", String.valueOf(max),
                "owner", owner == null ? "?" : Text.escape(owner),
                "world", gen.world(), "x", String.valueOf(gen.x()), "y", String.valueOf(gen.y()), "z", String.valueOf(gen.z()),
                "state", GenerationTask.state(plugin, gen),
                "mode", plugin.guiText("modes." + gen.mode().key() + ".name"),
                "placed", Text.time(Math.max(0, (System.currentTimeMillis() - gen.placedAt()) / 1000)));
        if (tier != null) {
            lore.addAll(tier.description());
        }
        Material icon = gen.corrupted()
                ? ItemBuilder.material(plugin.guiFile().get().getString("my-gens.corrupted-material", "COAL_BLOCK"), Material.COAL_BLOCK)
                : (tier == null ? Material.BARRIER : tier.block());
        return ItemBuilder.of(icon).name(tier == null ? "<red>" + gen.tierId() : tier.name()).lore(lore)
                .glow(!gen.corrupted()).hideAll().build();
    }

    private ItemStack production(GenTier tier) {
        long now = System.currentTimeMillis();
        double speed = plugin.events().speedMultiplier();
        long interval = plugin.generators().interval(gen);
        List<String> lore = new ArrayList<>(items().lines("generator.production-lore",
                "base", tier == null ? "-" : Text.number(tier.intervalMs() / 1000.0),
                "interval", Text.number(interval / speed / 1000.0),
                "speed", Text.number((plugin.generators().levelSpeed(gen.level()) - 1) * 100),
                "next", gen.corrupted() || tier == null ? "-" : Text.number(Math.max(0, gen.nextAt() - now) / 1000.0),
                "per_hour", tier == null || interval <= 0 ? "-" : plugin.money(tier.expectedValue() * 3_600_000.0 / (interval / speed)
                        * plugin.events().dropMultiplier()),
                "stored", Text.compact(gen.storedTotal()),
                "capacity", Text.compact(plugin.getConfig().getLong("generators.delivery.virtual-capacity", 2304))));
        EventManager.Active event = plugin.events().active();
        if (event == null) {
            lore.addAll(items().lines("generator.no-event-lore"));
        } else {
            lore.addAll(items().lines("generator.event-lore", "event", plugin.events().display(event.type()),
                    "time", Text.time(event.remainingSeconds()), "multiplier", Text.number(event.multiplier())));
        }
        String key = gen.corrupted() ? "generator.production-stopped" : "generator.production-name";
        return ItemBuilder.of(gen.corrupted() ? Material.REDSTONE_TORCH : Material.CLOCK).name(plugin.guiText(key))
                .lore(lore).hideAll().build();
    }

    private void dropTable(GenTier tier) {
        if (tier == null) {
            return;
        }
        int index = 0;
        for (GenDrop drop : tier.drops()) {
            if (index >= DROP_SLOTS.length) {
                break;
            }
            double chance = tier.chance(drop);
            List<String> lore = new ArrayList<>(items().lines("generator.drop-lore",
                    "rarity", rarity(chance), "chance", Text.number(chance), "amount", drop.amountText(),
                    "value", plugin.money(drop.value()), "total", plugin.money(drop.value() * drop.averageAmount())));
            if (!drop.commands().isEmpty()) {
                lore.addAll(items().lines("generator.command-lore", "commands", String.valueOf(drop.commands().size())));
            }
            Long stored = gen.stored().get(drop.key());
            if (stored != null && stored > 0) {
                lore.addAll(items().lines("generator.drop-stored-lore", "amount", Text.compact(stored)));
            }
            Material material = drop.hasItem() ? drop.material()
                    : ItemBuilder.material(plugin.guiFile().get().getString("generator.command-icon", "COMMAND_BLOCK"), Material.COMMAND_BLOCK);
            set(DROP_SLOTS[index++], ItemBuilder.of(material).name(plugin.registry().dropName(drop)).lore(lore)
                    .glow(chance < plugin.guiFile().get().getDouble("generator.rare-below", 5)).hideAll().build(), null);
        }
    }

    private String rarity(double chance) {
        if (chance < plugin.guiFile().get().getDouble("generator.rare-below", 5)) {
            return plugin.guiText("generator.rarity-rare");
        }
        if (chance < plugin.guiFile().get().getDouble("generator.enhanced-below", 25)) {
            return plugin.guiText("generator.rarity-enhanced");
        }
        return plugin.guiText("generator.rarity-normal");
    }

    private void upgradeTierButton(GenTier tier) {
        GenTier next = plugin.registry().next(tier);
        if (next == null) {
            set(11, items().button("generator-tier-max"), null);
            return;
        }
        double cost = tier.upgradeCost();
        ItemStack icon = items().button("generator-upgrade-tier", "next", next.name(), "cost", plugin.money(cost),
                "interval", Text.number(next.intervalMs() / 1000.0),
                "reset", plugin.getConfig().getBoolean("generators.levels.reset-on-tier-upgrade", true)
                        ? plugin.guiText("generator.level-resets") : "");
        set(11, icon, click -> confirm(expensive(cost), icon, plugin.guiText("confirm-details.upgrade")
                .replace("%next%", next.name()).replace("%cost%", plugin.money(cost)), () -> plugin.actions().upgrade(viewer, gen, false)));
    }

    private void upgradeLevelButton() {
        int max = plugin.generators().maxLevel();
        if (max <= 0) {
            return;
        }
        if (gen.level() >= max) {
            set(12, items().button("generator-level-max", "level", String.valueOf(gen.level()), "max", String.valueOf(max)), null);
            return;
        }
        double cost = plugin.generators().levelCost(gen);
        ItemStack icon = items().button("generator-upgrade-level",
                "level", String.valueOf(gen.level()), "next", String.valueOf(gen.level() + 1), "max", String.valueOf(max),
                "cost", plugin.money(cost),
                "speed", Text.number((plugin.generators().levelSpeed(gen.level()) - 1) * 100),
                "next_speed", Text.number((plugin.generators().levelSpeed(gen.level() + 1) - 1) * 100));
        set(12, icon, click -> confirm(expensive(cost), icon, plugin.guiText("confirm-details.level")
                .replace("%level%", String.valueOf(gen.level() + 1)).replace("%cost%", plugin.money(cost)),
                () -> plugin.actions().upgradeLevel(viewer, gen)));
    }

    private void modeButton() {
        List<GenMode> modes = plugin.actions().allowedModes();
        List<String> lore = new ArrayList<>();
        for (GenMode mode : modes) {
            lore.add(plugin.guiText(mode == gen.mode() ? "generator.mode-selected" : "generator.mode-other")
                    .replace("%mode%", plugin.guiText("modes." + mode.key() + ".name"))
                    .replace("%description%", plugin.guiText("modes." + mode.key() + ".description")));
        }
        set(15, items().button("generator-mode", lore, "mode", plugin.guiText("modes." + gen.mode().key() + ".name")), click -> {
            if (modes.size() > 1) {
                plugin.actions().cycleMode(viewer, gen);
            }
            open();
        });
    }
}
