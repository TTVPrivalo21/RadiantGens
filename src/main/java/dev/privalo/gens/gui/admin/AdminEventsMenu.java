package dev.privalo.gens.gui.admin;

import dev.privalo.gens.RadiantGens;
import dev.privalo.gens.event.EventManager;
import dev.privalo.gens.event.EventType;
import dev.privalo.gens.gui.Menu;
import dev.privalo.gens.util.Durations;
import dev.privalo.gens.util.ItemBuilder;
import dev.privalo.gens.util.Text;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;

import java.util.ArrayList;
import java.util.List;

/**
 * Event control: status of the running event (time left, multiplier), one icon per event type (left = start
 * with the selected duration and multiplier, shift = stop it), duration and multiplier selectors cycling
 * through events.admin-durations / events.admin-multipliers ("default" = the type's own config), stop and reload.
 */
public final class AdminEventsMenu extends Menu {

    private static final int[] SLOTS = {11, 12, 13, 14, 15};

    /** -1 = the configured default of each type. */
    private final int durationIndex;
    private final int multiplierIndex;

    public AdminEventsMenu(RadiantGens plugin, Player viewer) {
        this(plugin, viewer, -1, -1);
    }

    private AdminEventsMenu(RadiantGens plugin, Player viewer, int durationIndex, int multiplierIndex) {
        super(plugin, viewer);
        this.durationIndex = durationIndex;
        this.multiplierIndex = multiplierIndex;
    }

    @Override
    protected String titleKey() {
        return "admin-events";
    }

    @Override
    protected int rows() {
        return 5;
    }

    private List<Long> durations() {
        List<Long> list = new ArrayList<>();
        for (String text : plugin.getConfig().getStringList("events.admin-durations")) {
            long seconds = Durations.seconds(text, -1);
            if (seconds > 0) {
                list.add(seconds);
            }
        }
        return list;
    }

    private List<Double> multipliers() {
        List<Double> list = new ArrayList<>();
        for (Double value : plugin.getConfig().getDoubleList("events.admin-multipliers")) {
            if (value != null && value > 0) {
                list.add(value);
            }
        }
        return list;
    }

    /** Next index in a cycle that includes -1 ("default"). */
    private static int cycle(int index, int size, boolean backwards) {
        if (size == 0) {
            return -1;
        }
        int next = index + (backwards ? -1 : 1);
        if (next >= size) {
            return -1;
        }
        return next < -1 ? size - 1 : next;
    }

    @Override
    protected void build() {
        List<Long> durations = durations();
        List<Double> multipliers = multipliers();
        long seconds = durationIndex >= 0 && durationIndex < durations.size() ? durations.get(durationIndex) : 0;
        double multiplier = multiplierIndex >= 0 && multiplierIndex < multipliers.size() ? multipliers.get(multiplierIndex) : 0;
        String defaultText = plugin.guiText("admin-events.default");

        EventManager.Active active = plugin.events().active();
        set(4, items().button(active == null ? "event-status-none" : "event-status",
                "event", active == null ? plugin.guiText("summary.no-event") : plugin.events().display(active.type()),
                "time", active == null ? "-" : Text.time(active.remainingSeconds()),
                "multiplier", active == null ? "-" : Text.number(active.multiplier())), null);
        EventType[] types = EventType.values();
        for (int i = 0; i < types.length && i < SLOTS.length; i++) {
            EventType type = types[i];
            boolean running = active != null && active.type() == type;
            long typeSeconds = seconds > 0 ? seconds : plugin.events().defaultSeconds(type);
            double typeMultiplier = multiplier > 0 ? multiplier : plugin.events().defaultMultiplier(type);
            set(SLOTS[i], ItemBuilder.of(plugin.getConfig().getString("events.types." + type.name() + ".icon", "CLOCK"), Material.CLOCK)
                    .name(plugin.events().display(type))
                    .lore(plugin.getConfig().getString("events.types." + type.name() + ".description", ""))
                    .lore(items().lines("admin-events.lore", "time", Text.time(typeSeconds),
                            "multiplier", Text.number(typeMultiplier),
                            "state", plugin.guiText(running ? "admin-events.running" : "admin-events.idle"),
                            "remaining", running ? Text.time(active.remainingSeconds()) : "-",
                            "enabled", plugin.events().enabled(type) ? "✔" : "✘"))
                    .glow(running)
                    .hideAll()
                    .build(), click -> {
                if (click.isShiftClick()) {
                    if (running) {
                        plugin.events().end(true);
                    } else {
                        plugin.msg().send(viewer, "event-none");
                    }
                } else {
                    plugin.events().begin(type, typeSeconds, typeMultiplier);
                    plugin.msg().send(viewer, "admin-event-started", "event", plugin.events().display(type),
                            "time", Text.time(typeSeconds), "multiplier", Text.number(typeMultiplier));
                }
                open();
            });
        }
        set(22, items().button("event-stop"), click -> {
            if (!plugin.events().end(true)) {
                plugin.msg().send(viewer, "event-none");
            }
            open();
        });
        set(29, items().button("admin-event-duration", "value", seconds > 0 ? Text.time(seconds) : defaultText),
                click -> new AdminEventsMenu(plugin, viewer, click == ClickType.SHIFT_LEFT || click == ClickType.SHIFT_RIGHT ? -1
                        : cycle(durationIndex, durations.size(), click.isRightClick()), multiplierIndex).open());
        set(31, items().button("admin-reload"), click -> {
            long ms = plugin.reload();
            plugin.msg().send(viewer, "reloaded", "ms", String.valueOf(ms));
            open();
        });
        set(33, items().button("admin-event-multiplier", "value", multiplier > 0 ? "x" + Text.number(multiplier) : defaultText),
                click -> new AdminEventsMenu(plugin, viewer, durationIndex, click == ClickType.SHIFT_LEFT || click == ClickType.SHIFT_RIGHT ? -1
                        : cycle(multiplierIndex, multipliers.size(), click.isRightClick())).open());
        back(() -> new AdminMenu(plugin, viewer).open());
    }
}
