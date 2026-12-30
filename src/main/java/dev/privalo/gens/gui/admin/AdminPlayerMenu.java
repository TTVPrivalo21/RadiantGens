package dev.privalo.gens.gui.admin;

import dev.privalo.gens.RadiantGens;
import dev.privalo.gens.data.PlayerData;
import dev.privalo.gens.gui.GenFilter;
import dev.privalo.gens.gui.Menu;
import dev.privalo.gens.util.Inventories;
import dev.privalo.gens.util.ItemBuilder;
import dev.privalo.gens.util.Text;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.inventory.ItemStack;

import java.util.UUID;
import java.util.function.Consumer;

/**
 * Admin view of one player, online or offline: generators (explorer filtered by owner), extra slots, tokens,
 * personal multiplier, free repair of every corrupted generator, delete all generators (with confirmation),
 * teleport to the player and quick delivery (catalog aimed at them, hoe). Offline data is read and written
 * through the storage thread (DataManager#edit), so changes are never lost.
 */
public final class AdminPlayerMenu extends Menu {

    private final UUID target;
    private final String targetName;
    private PlayerData offline;
    private boolean loading;

    public AdminPlayerMenu(RadiantGens plugin, Player viewer, UUID target, String targetName) {
        super(plugin, viewer);
        this.target = target;
        this.targetName = targetName;
    }

    @Override
    protected String titleKey() {
        return "admin-player";
    }

    @Override
    protected String[] titlePlaceholders() {
        return new String[]{"player", targetName};
    }

    @Override
    protected int rows() {
        return 5;
    }

    private static int step(ClickType click, int small, int big) {
        return click.isShiftClick() ? big : small;
    }

    /** Current data: cached (online) or the last offline copy loaded; null while loading. */
    private PlayerData data() {
        PlayerData cached = plugin.data().get(target);
        return cached != null ? cached : offline;
    }

    /** Applies a change to the player's data (online or offline) and reopens the menu with the result. */
    private void change(Consumer<PlayerData> action) {
        plugin.data().edit(target, targetName, data -> {
            action.accept(data);
            data.markDirty();
            if (plugin.data().get(target) == null) {
                offline = data;
            }
            if (viewer.isOnline() && plugin.menus().viewing(viewer) == this) {
                open();
            }
        });
    }

    @Override
    protected void build() {
        PlayerData data = data();
        Player online = Bukkit.getPlayer(target);
        if (data == null) {
            set(22, items().button("admin-loading"), null);
            if (!loading) {
                loading = true;
                plugin.data().edit(target, targetName, loaded -> {
                    offline = loaded;
                    if (viewer.isOnline() && plugin.menus().viewing(viewer) == this) {
                        open();
                    }
                });
            }
            set(40, items().button("back"), click -> new AdminPlayersMenu(plugin, viewer, 0).open());
            return;
        }
        set(4, ItemBuilder.of(Material.PLAYER_HEAD).skull(Bukkit.getOfflinePlayer(target)).name("<#FFD45E>" + Text.escape(targetName))
                .lore(items().lines("admin-player.lore",
                        "status", plugin.guiText(online != null ? "admin-player.online" : "admin-player.offline"),
                        "gens", String.valueOf(plugin.generators().count(target)),
                        "max", online != null ? String.valueOf(plugin.generators().maxSlots(online)) : "?",
                        "extra", String.valueOf(data.extraSlots()),
                        "corrupted", String.valueOf(plugin.generators().corrupted(target)),
                        "tokens", Text.compact(data.tokens()),
                        "multiplier", Text.number(data.multiplier()),
                        "total", online != null ? Text.number(plugin.sell().totalMultiplier(online)) : "?",
                        "prestige", String.valueOf(data.prestige()),
                        "sold", plugin.money(data.totalSold()),
                        "highest", String.valueOf(data.highestTier())))
                .build(), null);
        set(19, items().button("admin-view-gens", "amount", String.valueOf(plugin.generators().count(target))), click ->
                new AdminGensMenu(plugin, viewer, target, targetName, 0, GenFilter.ALL).open());
        set(20, items().button("admin-slots", "extra", String.valueOf(data.extraSlots())), click -> {
            int delta = step(click, 1, 5) * (click.isRightClick() ? -1 : 1);
            change(d -> d.setExtraSlots(Math.max(0, d.extraSlots() + delta)));
        });
        set(21, items().button("admin-tokens", "tokens", Text.compact(data.tokens())), click -> {
            long delta = (long) step(click, 100, 1000) * (click.isRightClick() ? -1 : 1);
            change(d -> d.setTokens(Math.max(0, d.tokens() + delta)));
        });
        set(22, items().button("admin-multiplier", "multiplier", Text.number(data.multiplier())), click -> {
            double delta = (click.isShiftClick() ? 0.5 : 0.1) * (click.isRightClick() ? -1 : 1);
            change(d -> d.setMultiplier(Math.max(0, Math.round((d.multiplier() + delta) * 100.0) / 100.0)));
        });
        set(23, items().button("admin-repair", "amount", String.valueOf(plugin.generators().corrupted(target))), click -> {
            int repaired = 0;
            for (dev.privalo.gens.gen.Generator gen : plugin.generators().owned(target)) {
                if (gen.corrupted()) {
                    plugin.generators().setCorrupted(gen, false);
                    repaired++;
                }
            }
            plugin.msg().send(viewer, "admin-repaired", "amount", String.valueOf(repaired), "player", targetName);
            open();
        });
        ItemStack clear = items().button("admin-clear", "amount", String.valueOf(plugin.generators().count(target)));
        set(24, clear, click -> confirm(true, clear, plugin.guiText("confirm-details.admin-clear")
                .replace("%player%", targetName).replace("%amount%", String.valueOf(plugin.generators().count(target))), () -> {
            int removed = plugin.generators().clear(target);
            plugin.msg().send(viewer, "admin-cleared", "amount", String.valueOf(removed), "player", targetName);
        }));
        if (online != null) {
            set(25, items().button("admin-teleport-player"), click -> {
                viewer.teleport(online);
                close();
            });
            set(30, items().button("admin-give-catalog"), click -> new AdminCatalogMenu(plugin, viewer, target, 0).open());
            set(32, items().button("admin-give-hoe"), click -> {
                Inventories.give(online, plugin.hoes().create(online, 1));
                plugin.msg().send(viewer, "admin-given", "item", "Harvester Hoe", "player", targetName, "amount", "1");
            });
        } else {
            set(25, items().button("admin-player-offline"), null);
        }
        set(40, items().button("back"), click -> new AdminPlayersMenu(plugin, viewer, 0).open());
    }
}
