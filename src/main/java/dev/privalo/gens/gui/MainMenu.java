package dev.privalo.gens.gui;

import dev.privalo.gens.RadiantGens;
import dev.privalo.gens.data.PlayerData;
import dev.privalo.gens.economy.SellService;
import dev.privalo.gens.event.EventManager;
import dev.privalo.gens.gui.admin.AdminMenu;
import dev.privalo.gens.util.ItemBuilder;
import dev.privalo.gens.util.Text;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/** /gens: summary plus access to every player feature. */
public final class MainMenu extends Menu {

    public MainMenu(RadiantGens plugin, Player viewer) {
        super(plugin, viewer);
    }

    @Override
    protected String titleKey() {
        return "main";
    }

    @Override
    protected int rows() {
        return 5;
    }

    @Override
    protected void build() {
        PlayerData data = plugin.data().get(viewer);
        EventManager.Active event = plugin.events().active();
        int position = plugin.generators().topPosition(viewer.getUniqueId());
        set(4, ItemBuilder.of(Material.PLAYER_HEAD).skull(viewer)
                .name(plugin.guiText("summary.name").replace("%player%", viewer.getName()))
                .lore(items().lines("summary.lore",
                        "used", String.valueOf(plugin.generators().count(viewer.getUniqueId())),
                        "max", String.valueOf(plugin.generators().maxSlots(viewer)),
                        "corrupted", String.valueOf(plugin.generators().corrupted(viewer.getUniqueId())),
                        "multiplier", Text.number(plugin.sell().totalMultiplier(viewer)),
                        "event", event == null ? plugin.guiText("summary.no-event") : plugin.events().display(event.type()),
                        "event_time", event == null ? "-" : Text.time(event.remainingSeconds()),
                        "balance", plugin.vault().available() ? plugin.money(plugin.vault().balance(viewer)) : "-",
                        "tokens", Text.compact(data.tokens()),
                        "top", position <= 0 ? "-" : "#" + position))
                .build(), null);
        infoPanels(event);
        set(19, items().button("shop"), click -> new ShopMenu(plugin, viewer, 0).open());
        set(20, items().button("upgrade"), click -> new UpgradeMenu(plugin, viewer, 0).open());
        set(21, items().button("my-gens", "amount", String.valueOf(plugin.generators().count(viewer.getUniqueId()))),
                click -> new MyGensMenu(plugin, viewer, viewer.getUniqueId(), viewer.getName(), 0).open());
        set(22, items().button("sellwand-shop"), click -> new SellwandShopMenu(plugin, viewer).open());
        set(23, items().button("token-shop", "tokens", Text.compact(data.tokens())), click -> new TokenShopMenu(plugin, viewer, 0).open());
        set(24, items().button("hoe"), click -> {
            if (plugin.hoes().isHoe(viewer.getInventory().getItemInMainHand())) {
                new HoeMenu(plugin, viewer).open();
            } else {
                plugin.msg().send(viewer, "hoe-not-holding");
            }
        });
        set(25, items().button("settings"), click -> new SettingsMenu(plugin, viewer).open());
        ItemStack collectAll = items().button("collect-all");
        set(29, collectAll, click -> confirm(asks("collect-all"), collectAll, plugin.guiText("confirm-details.collect-all"),
                () -> plugin.actions().collectAll(viewer)));
        set(31, items().button("top"), click -> new TopMenu(plugin, viewer, 0).open());
        ItemStack repairAll = items().button("repair-all");
        set(33, repairAll, click -> confirm(asks("repair-all"), repairAll, plugin.guiText("confirm-details.repair-all"),
                () -> plugin.actions().repairAll(viewer)));
        set(40, items().button("close"), click -> close());
        if (viewer.hasPermission("radiantgens.admin")) {
            set(44, items().button("admin"), click -> new AdminMenu(plugin, viewer).open());
        }
    }

    /** Row 1: sell multiplier breakdown, active event with its time left, and generator slots / status. */
    private void infoPanels(EventManager.Active event) {
        SellService.Breakdown b = plugin.sell().breakdown(viewer);
        set(11, items().button("info-multiplier", "total", Text.number(b.total()), "base", Text.number(b.base()),
                "rank", Text.number(b.rank()), "personal", Text.number(b.personal()),
                "prestige", Text.number(b.prestige()), "event", Text.number(b.event())), null);
        if (event == null) {
            set(13, items().button("info-event-none"), null);
        } else {
            set(13, items().button("info-event", "event", plugin.events().display(event.type()),
                    "time", Text.time(event.remainingSeconds()), "multiplier", Text.number(event.multiplier()),
                    "description", plugin.getConfig().getString("events.types." + event.type().name() + ".description", "")), null);
        }
        int used = plugin.generators().count(viewer.getUniqueId());
        int max = plugin.generators().maxSlots(viewer);
        long stored = 0;
        for (dev.privalo.gens.gen.Generator gen : plugin.generators().owned(viewer.getUniqueId())) {
            stored += gen.storedTotal();
        }
        set(15, items().button("info-slots", "used", String.valueOf(used), "max", String.valueOf(max),
                "free", String.valueOf(Math.max(0, max - used)),
                "corrupted", String.valueOf(plugin.generators().corrupted(viewer.getUniqueId())),
                "stored", Text.compact(stored)), null);
    }
}
