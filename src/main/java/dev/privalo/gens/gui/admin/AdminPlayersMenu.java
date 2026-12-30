package dev.privalo.gens.gui.admin;

import dev.privalo.gens.RadiantGens;
import dev.privalo.gens.data.PlayerData;
import dev.privalo.gens.gen.Generator;
import dev.privalo.gens.gui.Menu;
import dev.privalo.gens.util.ItemBuilder;
import dev.privalo.gens.util.Text;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Players to manage: everyone online plus every owner of a placed generator (offline too). The "all stored
 * players" button also lists everyone saved in the database (loaded on the storage thread).
 */
public final class AdminPlayersMenu extends Menu {

    private record Entry(UUID uuid, String name, boolean online) {
    }

    private final int page;
    private final List<PlayerData.Record> stored;

    public AdminPlayersMenu(RadiantGens plugin, Player viewer, int page) {
        this(plugin, viewer, page, null);
    }

    private AdminPlayersMenu(RadiantGens plugin, Player viewer, int page, List<PlayerData.Record> stored) {
        super(plugin, viewer);
        this.page = page;
        this.stored = stored;
    }

    @Override
    protected String titleKey() {
        return "admin-players";
    }

    @Override
    protected int rows() {
        return 6;
    }

    private List<Entry> entries() {
        Map<UUID, Entry> byId = new LinkedHashMap<>();
        for (Player player : Bukkit.getOnlinePlayers()) {
            byId.put(player.getUniqueId(), new Entry(player.getUniqueId(), player.getName(), true));
        }
        for (Generator gen : plugin.generators().all()) {
            byId.computeIfAbsent(gen.owner(), uuid -> new Entry(uuid, nameOf(uuid, null), false));
        }
        if (stored != null) {
            for (PlayerData.Record record : stored) {
                byId.computeIfAbsent(record.uuid(), uuid -> new Entry(uuid, nameOf(uuid, record.name()), false));
            }
        }
        List<Entry> list = new ArrayList<>(byId.values());
        list.sort(Comparator.comparing(Entry::online).reversed().thenComparing(Entry::name, String.CASE_INSENSITIVE_ORDER));
        return list;
    }

    private static String nameOf(UUID uuid, String fallback) {
        OfflinePlayer player = Bukkit.getOfflinePlayer(uuid);
        if (player.getName() != null) {
            return player.getName();
        }
        return fallback == null || fallback.isBlank() ? uuid.toString().substring(0, 8) : fallback;
    }

    @Override
    protected void build() {
        paged(entries(), page, entry -> ItemBuilder.of(Material.PLAYER_HEAD).skull(Bukkit.getOfflinePlayer(entry.uuid()))
                .name(plugin.guiText(entry.online() ? "admin-players.online-name" : "admin-players.offline-name")
                        .replace("%player%", Text.escape(entry.name())))
                .lore(items().lines("admin-players.lore",
                        "gens", String.valueOf(plugin.generators().count(entry.uuid())),
                        "corrupted", String.valueOf(plugin.generators().corrupted(entry.uuid()))))
                .build(), entry -> click -> new AdminPlayerMenu(plugin, viewer, entry.uuid(), entry.name()).open(),
                p -> new AdminPlayersMenu(plugin, viewer, p, stored).open());
        if (stored == null) {
            set(47, items().button("admin-load-stored"), click -> plugin.data().allPlayers(records -> {
                if (viewer.isOnline()) {
                    new AdminPlayersMenu(plugin, viewer, 0, records).open();
                }
            }));
        }
        back(() -> new AdminMenu(plugin, viewer).open());
    }
}
