package dev.privalo.gens.gui.admin;

import dev.privalo.gens.RadiantGens;
import dev.privalo.gens.gen.GenTier;
import dev.privalo.gens.gen.GenerationTask;
import dev.privalo.gens.gen.Generator;
import dev.privalo.gens.gui.GenFilter;
import dev.privalo.gens.gui.GeneratorMenu;
import dev.privalo.gens.gui.Menu;
import dev.privalo.gens.util.ItemBuilder;
import dev.privalo.gens.util.Text;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * Generator explorer for admins: every generator of the server, or of one owner, 28 per page with a filter.
 * Left-click teleports to the generator, right-click opens its menu (full control), shift + right-click
 * teleports to its owner (online) and shift + left-click toggles corruption (testing).
 * Bottom bar: repair everything listed (free) and, when filtered by owner, delete all their generators.
 */
public final class AdminGensMenu extends Menu {

    private final UUID owner;
    private final String ownerName;
    private final int page;
    private final GenFilter filter;

    /** @param owner null = every generator of the server */
    public AdminGensMenu(RadiantGens plugin, Player viewer, UUID owner, String ownerName, int page, GenFilter filter) {
        super(plugin, viewer);
        this.owner = owner;
        this.ownerName = ownerName;
        this.page = page;
        this.filter = filter;
    }

    @Override
    protected String titleKey() {
        return "admin-gens";
    }

    @Override
    protected String[] titlePlaceholders() {
        return new String[]{"owner", owner == null ? plugin.guiText("admin-gens.all-owners") : ownerName};
    }

    @Override
    protected int rows() {
        return 6;
    }

    private List<Generator> listed() {
        List<Generator> gens = new ArrayList<>();
        for (Generator gen : owner == null ? plugin.generators().all() : plugin.generators().owned(owner)) {
            if (filter.test(gen)) {
                gens.add(gen);
            }
        }
        gens.sort(Comparator.comparing(Generator::corrupted).reversed()
                .thenComparing(Generator::world)
                .thenComparing(gen -> gen.tier() == null ? 0 : -gen.tier().number()));
        return gens;
    }

    private void reopen(int newPage, GenFilter newFilter) {
        new AdminGensMenu(plugin, viewer, owner, ownerName, newPage, newFilter).open();
    }

    @Override
    protected void build() {
        List<Generator> gens = listed();
        paged(gens, page, this::icon, gen -> click -> {
            switch (click) {
                case RIGHT -> new GeneratorMenu(plugin, viewer, gen, this::open).open();
                case SHIFT_LEFT -> {
                    plugin.generators().setCorrupted(gen, !gen.corrupted());
                    open();
                }
                case SHIFT_RIGHT -> {
                    Player target = Bukkit.getPlayer(gen.owner());
                    if (target == null) {
                        plugin.msg().send(viewer, "admin-owner-offline");
                    } else {
                        viewer.teleport(target);
                        close();
                    }
                }
                default -> teleport(gen);
            }
        }, p -> reopen(p, filter));
        int corrupted = (int) gens.stream().filter(Generator::corrupted).count();
        set(4, items().button("admin-gens-info", "amount", String.valueOf(gens.size()), "corrupted", String.valueOf(corrupted),
                "filter", plugin.guiText("filters." + filter.key())), null);
        ItemStack repair = items().button("admin-repair-listed", "amount", String.valueOf(corrupted));
        set(47, repair, click -> confirm(corrupted > 0, repair, plugin.guiText("confirm-details.admin-repair")
                .replace("%amount%", String.valueOf(corrupted)), () -> {
            int repaired = 0;
            for (Generator gen : listed()) {
                if (gen.corrupted() && plugin.generators().valid(gen)) {
                    plugin.generators().setCorrupted(gen, false);
                    repaired++;
                }
            }
            plugin.msg().send(viewer, "admin-repaired", "amount", String.valueOf(repaired),
                    "player", owner == null ? plugin.guiText("admin-gens.all-owners") : ownerName);
        }));
        set(48, items().button("filter", List.of(), "filter", plugin.guiText("filters." + filter.key())),
                click -> reopen(0, filter.next()));
        if (owner != null) {
            ItemStack clear = items().button("admin-clear", "amount", String.valueOf(plugin.generators().count(owner)));
            set(51, clear, click -> confirm(true, clear, plugin.guiText("confirm-details.admin-clear")
                    .replace("%player%", ownerName).replace("%amount%", String.valueOf(plugin.generators().count(owner))), () -> {
                int removed = plugin.generators().clear(owner);
                plugin.msg().send(viewer, "admin-cleared", "amount", String.valueOf(removed), "player", ownerName);
            }));
        }
        back(() -> {
            if (owner == null) {
                new AdminMenu(plugin, viewer).open();
            } else {
                new AdminPlayerMenu(plugin, viewer, owner, ownerName).open();
            }
        });
    }

    private void teleport(Generator gen) {
        World world = gen.bukkitWorld();
        if (world == null) {
            plugin.msg().send(viewer, "admin-world-missing", "world", gen.world());
            return;
        }
        Location to = new Location(world, gen.x() + 0.5, gen.y() + 1.0, gen.z() + 0.5, viewer.getLocation().getYaw(),
                viewer.getLocation().getPitch());
        viewer.teleport(to);
        plugin.msg().send(viewer, "admin-teleported", "world", gen.world(), "x", String.valueOf(gen.x()),
                "y", String.valueOf(gen.y()), "z", String.valueOf(gen.z()));
        close();
    }

    private ItemStack icon(Generator gen) {
        GenTier tier = gen.tier();
        String ownerText = Bukkit.getOfflinePlayer(gen.owner()).getName();
        List<String> lore = new ArrayList<>(items().lines("admin-gens.lore",
                "owner", ownerText == null ? "?" : Text.escape(ownerText),
                "world", gen.world(), "x", String.valueOf(gen.x()), "y", String.valueOf(gen.y()), "z", String.valueOf(gen.z()),
                "state", GenerationTask.state(plugin, gen),
                "level", String.valueOf(gen.level()),
                "mode", plugin.guiText("modes." + gen.mode().key() + ".name"),
                "stored", Text.compact(gen.storedTotal()),
                "loaded", gen.loaded() ? "✔" : "✘"));
        Material material = gen.corrupted()
                ? ItemBuilder.material(plugin.guiFile().get().getString("my-gens.corrupted-material", "COAL_BLOCK"), Material.COAL_BLOCK)
                : (tier == null ? Material.BARRIER : tier.block());
        return ItemBuilder.of(material).name(tier == null ? "<red>" + gen.tierId() : tier.name()).lore(lore)
                .glow(gen.corrupted()).hideAll().build();
    }
}
