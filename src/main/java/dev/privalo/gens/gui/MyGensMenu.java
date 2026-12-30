package dev.privalo.gens.gui;

import dev.privalo.gens.RadiantGens;
import dev.privalo.gens.gen.GenTier;
import dev.privalo.gens.gen.GenerationTask;
import dev.privalo.gens.gen.Generator;
import dev.privalo.gens.util.ItemBuilder;
import dev.privalo.gens.util.Text;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * "Mis Generadores": the player's generators (corrupted first, then highest tier), 28 per page, with a filter
 * (all / active / corrupted / with stored drops). Left-click opens the generator's own menu, right-click
 * upgrades it straight away. Bottom bar: collect all and repair all (both with confirmation).
 */
public final class MyGensMenu extends Menu {

    private final UUID target;
    private final String targetName;
    private final int page;
    private final GenFilter filter;

    public MyGensMenu(RadiantGens plugin, Player viewer, UUID target, String targetName, int page) {
        this(plugin, viewer, target, targetName, page, GenFilter.ALL);
    }

    public MyGensMenu(RadiantGens plugin, Player viewer, UUID target, String targetName, int page, GenFilter filter) {
        super(plugin, viewer);
        this.target = target;
        this.targetName = targetName;
        this.page = page;
        this.filter = filter;
    }

    @Override
    protected String titleKey() {
        return "my-gens";
    }

    @Override
    protected String[] titlePlaceholders() {
        return new String[]{"player", targetName};
    }

    @Override
    protected int rows() {
        return 6;
    }

    @Override
    protected void build() {
        List<Generator> gens = new ArrayList<>();
        for (Generator gen : plugin.generators().owned(target)) {
            if (filter.test(gen)) {
                gens.add(gen);
            }
        }
        gens.sort(Comparator.comparing(Generator::corrupted).reversed()
                .thenComparing(gen -> gen.tier() == null ? 0 : -gen.tier().number()));
        paged(gens, page, this::icon, gen -> click -> {
            if (click == ClickType.RIGHT || click == ClickType.SHIFT_RIGHT) {
                plugin.actions().upgrade(viewer, gen, false);
                open();
            } else {
                new GeneratorMenu(plugin, viewer, gen, this::open).open();
            }
        }, p -> new MyGensMenu(plugin, viewer, target, targetName, p, filter).open());
        set(48, items().button("filter", filterLore(), "filter", plugin.guiText("filters." + filter.key())),
                click -> new MyGensMenu(plugin, viewer, target, targetName, 0, filter.next()).open());
        if (target.equals(viewer.getUniqueId())) {
            ItemStack collectAll = items().button("collect-all");
            set(47, collectAll, click -> confirm(asks("collect-all"), collectAll, plugin.guiText("confirm-details.collect-all"),
                    () -> plugin.actions().collectAll(viewer)));
            ItemStack repairAll = items().button("repair-all");
            set(51, repairAll, click -> confirm(asks("repair-all"), repairAll, plugin.guiText("confirm-details.repair-all"),
                    () -> plugin.actions().repairAll(viewer)));
        }
        back(() -> new MainMenu(plugin, viewer).open());
    }

    private List<String> filterLore() {
        List<String> lore = new ArrayList<>();
        for (GenFilter f : GenFilter.values()) {
            lore.add(plugin.guiText(f == filter ? "filters.selected" : "filters.other")
                    .replace("%filter%", plugin.guiText("filters." + f.key())));
        }
        return lore;
    }

    private ItemStack icon(Generator gen) {
        GenTier tier = gen.tier();
        long interval = plugin.generators().interval(gen);
        List<String> lore = new ArrayList<>(items().lines("my-gens.lore",
                "world", gen.world(), "x", String.valueOf(gen.x()), "y", String.valueOf(gen.y()), "z", String.valueOf(gen.z()),
                "state", GenerationTask.state(plugin, gen),
                "level", String.valueOf(gen.level()), "max_level", String.valueOf(plugin.generators().maxLevel()),
                "mode", plugin.guiText("modes." + gen.mode().key() + ".name"),
                "interval", tier == null ? "-" : Text.number(interval / plugin.events().speedMultiplier() / 1000.0),
                "stored", Text.compact(gen.storedTotal())));
        lore.addAll(plugin.actions().storedLines(gen, plugin.guiText("my-gens.stored-line")));
        if (gen.corrupted() && tier != null) {
            lore.addAll(items().lines("my-gens.corrupted-lore", "cost", plugin.money(GenerationTask.repairCost(plugin, tier))));
        } else {
            GenTier next = tier == null ? null : plugin.registry().next(tier);
            lore.addAll(items().lines(next == null ? "my-gens.actions-max" : "my-gens.actions",
                    "next", next == null ? "-" : next.name(), "cost", tier == null ? "-" : plugin.money(tier.upgradeCost())));
        }
        Material material = gen.corrupted()
                ? ItemBuilder.material(plugin.guiFile().get().getString("my-gens.corrupted-material", "COAL_BLOCK"), Material.COAL_BLOCK)
                : (tier == null ? Material.BARRIER : tier.block());
        String name = tier == null ? "<red>" + gen.tierId() : tier.name();
        if (gen.level() > 0) {
            name += plugin.guiText("my-gens.level-suffix").replace("%level%", String.valueOf(gen.level()));
        }
        return ItemBuilder.of(material).name(name).lore(lore).glow(!gen.stored().isEmpty()).hideAll().build();
    }
}
