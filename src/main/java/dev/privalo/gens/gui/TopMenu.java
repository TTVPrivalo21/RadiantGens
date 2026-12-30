package dev.privalo.gens.gui;

import dev.privalo.gens.RadiantGens;
import dev.privalo.gens.util.ItemBuilder;
import dev.privalo.gens.util.Text;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Ranking of every player by generator power (sum of the tier numbers of their placed generators), 28 per page. */
public final class TopMenu extends Menu {

    private record Entry(int position, UUID uuid, double power) {
    }

    private final int page;

    public TopMenu(RadiantGens plugin, Player viewer, int page) {
        super(plugin, viewer);
        this.page = page;
    }

    @Override
    protected String titleKey() {
        return "top";
    }

    @Override
    protected int rows() {
        return 6;
    }

    @Override
    protected void build() {
        List<Map.Entry<UUID, Double>> top = plugin.generators().top();
        List<Entry> entries = new ArrayList<>(top.size());
        for (int i = 0; i < top.size(); i++) {
            entries.add(new Entry(i + 1, top.get(i).getKey(), top.get(i).getValue()));
        }
        paged(entries, page, entry -> {
            OfflinePlayer player = Bukkit.getOfflinePlayer(entry.uuid());
            String name = player.getName() == null ? "?" : player.getName();
            boolean self = entry.uuid().equals(viewer.getUniqueId());
            return ItemBuilder.of(Material.PLAYER_HEAD).skull(player)
                    .name(plugin.guiText(self ? "top.self-name" : "top.name").replace("%position%", String.valueOf(entry.position()))
                            .replace("%player%", Text.escape(name)))
                    .lore(items().lines("top.lore", "power", Text.compact(entry.power()),
                            "gens", String.valueOf(plugin.generators().count(entry.uuid()))))
                    .glow(self)
                    .build();
        }, entry -> null, p -> new TopMenu(plugin, viewer, p).open());
        int position = plugin.generators().topPosition(viewer.getUniqueId());
        set(4, items().button("top-self", "position", position <= 0 ? "-" : "#" + position,
                "players", String.valueOf(top.size())), position <= 0 ? null : click -> {
            int target = (position - 1) / 28;
            if (target != page) {
                new TopMenu(plugin, viewer, target).open();
            }
        });
        back(() -> new MainMenu(plugin, viewer).open());
    }
}
