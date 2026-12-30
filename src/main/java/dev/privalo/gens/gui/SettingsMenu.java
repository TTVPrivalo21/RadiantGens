package dev.privalo.gens.gui;

import dev.privalo.gens.RadiantGens;
import dev.privalo.gens.data.PlayerData;
import dev.privalo.gens.data.Setting;
import dev.privalo.gens.util.ItemBuilder;
import org.bukkit.Material;
import org.bukkit.entity.Player;

/** Personal settings: auto-sell, alerts, boss bar, sounds, action bar and sale summaries. */
public final class SettingsMenu extends Menu {

    public SettingsMenu(RadiantGens plugin, Player viewer) {
        super(plugin, viewer);
    }

    @Override
    protected String titleKey() {
        return "settings";
    }

    @Override
    protected int rows() {
        return 4;
    }

    @Override
    protected void build() {
        PlayerData data = plugin.data().get(viewer);
        int[] slots = {10, 11, 12, 13, 14, 15, 16};
        Setting[] settings = Setting.values();
        for (int i = 0; i < settings.length && i < slots.length; i++) {
            Setting setting = settings[i];
            boolean on = data.setting(setting);
            String base = "settings." + setting.key();
            Material material = ItemBuilder.material(plugin.guiFile().get().getString(base + ".material", "PAPER"), Material.PAPER);
            set(slots[i], ItemBuilder.of(on ? material : Material.GRAY_DYE)
                    .name(plugin.guiText(base + ".name"))
                    .lore(items().lines(base + ".lore"))
                    .lore(plugin.guiText(on ? "settings.state-on" : "settings.state-off"))
                    .glow(on)
                    .hideAll()
                    .build(), click -> {
                if (setting == Setting.AUTO_SELL && !viewer.hasPermission("radiantgens.autosell")) {
                    plugin.msg().send(viewer, "no-permission");
                    return;
                }
                data.toggle(setting);
                plugin.msg().send(viewer, "setting-toggled", "setting", plugin.guiText(base + ".name"),
                        "state", plugin.guiText(data.setting(setting) ? "settings.state-on" : "settings.state-off"));
                open();
            });
        }
        back(() -> new MainMenu(plugin, viewer).open());
    }
}
