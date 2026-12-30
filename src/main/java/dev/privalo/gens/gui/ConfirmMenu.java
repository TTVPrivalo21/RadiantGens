package dev.privalo.gens.gui;

import dev.privalo.gens.RadiantGens;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/**
 * Generic yes / no screen used before destructive or expensive actions (pickup a generator, collect or clear
 * everything, prestige, big purchases). The action runs once; afterwards {@code after} reopens the previous menu.
 */
public final class ConfirmMenu extends Menu {

    private final ItemStack subject;
    private final String detail;
    private final Runnable action;
    private final Runnable after;
    private boolean done;

    /**
     * @param subject icon of what is being confirmed (shown in the centre)
     * @param detail  one MiniMessage line describing the action (cost, amount...)
     * @param action  runs on "confirm"
     * @param after   runs after confirm or cancel (usually reopens the previous menu); may be null to close
     */
    public ConfirmMenu(RadiantGens plugin, Player viewer, ItemStack subject, String detail, Runnable action, Runnable after) {
        super(plugin, viewer);
        this.subject = subject;
        this.detail = detail;
        this.action = action;
        this.after = after;
    }

    @Override
    protected String titleKey() {
        return "confirm";
    }

    @Override
    protected int rows() {
        return 3;
    }

    @Override
    protected void build() {
        set(13, subject, null);
        set(11, items().button("confirm", "detail", detail), click -> {
            if (done) {
                return;
            }
            done = true;
            action.run();
            leave();
        });
        set(15, items().button("cancel", "detail", detail), click -> leave());
    }

    private void leave() {
        if (after == null) {
            close();
        } else {
            after.run();
        }
    }
}
