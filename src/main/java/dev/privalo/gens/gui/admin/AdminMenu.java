package dev.privalo.gens.gui.admin;

import dev.privalo.gens.RadiantGens;
import dev.privalo.gens.gui.MainMenu;
import dev.privalo.gens.gui.Menu;
import org.bukkit.entity.Player;

/** /gens admin: quick delivery, generator explorer, players (online and offline), corrupted list, events and reload. */
public final class AdminMenu extends Menu {

    public AdminMenu(RadiantGens plugin, Player viewer) {
        super(plugin, viewer);
    }

    @Override
    protected String titleKey() {
        return "admin";
    }

    @Override
    protected int rows() {
        return 4;
    }

    @Override
    protected void build() {
        set(4, items().button("admin-info",
                "storage", plugin.data().storeName(),
                "gens", String.valueOf(plugin.generators().all().size()),
                "active", String.valueOf(plugin.generators().active().size()),
                "tiers", String.valueOf(plugin.registry().size()),
                "vault", plugin.vault().available() ? "✔" : "✘",
                "worldguard", plugin.protection().worldGuard() ? "✔" : "✘",
                "claims", plugin.protection().claims() ? "✔" : "✘",
                "papi", plugin.placeholders() ? "✔" : "✘",
                "version", plugin.getPluginMeta().getVersion()), null);
        set(10, items().button("admin-catalog"), click -> new AdminCatalogMenu(plugin, viewer, null, 0).open());
        set(11, items().button("admin-gens", "amount", String.valueOf(plugin.generators().all().size())),
                click -> new AdminGensMenu(plugin, viewer, null, "", 0, dev.privalo.gens.gui.GenFilter.ALL).open());
        set(12, items().button("admin-players"), click -> new AdminPlayersMenu(plugin, viewer, 0).open());
        set(14, items().button("admin-events"), click -> new AdminEventsMenu(plugin, viewer).open());
        int corrupted = 0;
        for (dev.privalo.gens.gen.Generator gen : plugin.generators().all()) {
            if (gen.corrupted()) {
                corrupted++;
            }
        }
        set(15, items().button("admin-corrupted", "amount", String.valueOf(corrupted)),
                click -> new AdminGensMenu(plugin, viewer, null, "", 0, dev.privalo.gens.gui.GenFilter.CORRUPTED).open());
        set(16, items().button("admin-reload"), click -> {
            long ms = plugin.reload();
            plugin.msg().send(viewer, "reloaded", "ms", String.valueOf(ms));
            open();
        });
        set(31, items().button("back"), click -> new MainMenu(plugin, viewer).open());
    }
}
