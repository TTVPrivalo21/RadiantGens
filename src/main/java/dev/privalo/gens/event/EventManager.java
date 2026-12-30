package dev.privalo.gens.event;

import dev.privalo.gens.RadiantGens;
import dev.privalo.gens.data.PlayerData;
import dev.privalo.gens.data.Setting;
import dev.privalo.gens.util.Durations;
import dev.privalo.gens.util.Fx;
import dev.privalo.gens.util.Messages;
import dev.privalo.gens.util.Text;
import net.kyori.adventure.bossbar.BossBar;
import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

/**
 * One dynamic event at a time (starting another replaces it). Events can be started by command / admin GUI or
 * automatically every events.auto.interval; the active event survives restarts through the storage state table
 * and is shown with a boss bar to players who keep that setting enabled.
 */
public final class EventManager {

    /** The running event. */
    public record Active(EventType type, double multiplier, long startedAt, long endsAt) {
        public long remainingSeconds() {
            return Math.max(0, (endsAt - System.currentTimeMillis()) / 1000);
        }

        public float progress() {
            long total = Math.max(1, endsAt - startedAt);
            return (float) Math.max(0, Math.min(1, (endsAt - System.currentTimeMillis()) / (double) total));
        }
    }

    private final RadiantGens plugin;
    private volatile Active active;
    private BossBar bar;
    private BukkitTask ticker;
    private long nextAuto;

    public EventManager(RadiantGens plugin) {
        this.plugin = plugin;
    }

    public void start() {
        if (ticker != null) {
            ticker.cancel();
        }
        scheduleAuto();
        ticker = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 20L, 20L);
    }

    public void stopTicker() {
        if (ticker != null) {
            ticker.cancel();
            ticker = null;
        }
        hideBar();
    }

    private void scheduleAuto() {
        long interval = Durations.millis(plugin.getConfig().getString("events.auto.interval", "2h"), 7_200_000);
        nextAuto = System.currentTimeMillis() + Math.max(60_000, interval);
    }

    /** Restores an event saved before the last shutdown. */
    public void restore(Map<String, String> state) {
        EventType type = EventType.parse(state.get("event.type"));
        if (type == null) {
            return;
        }
        try {
            long ends = Long.parseLong(state.getOrDefault("event.ends", "0"));
            long started = Long.parseLong(state.getOrDefault("event.started", "0"));
            double multiplier = Double.parseDouble(state.getOrDefault("event.multiplier", "1"));
            if (ends > System.currentTimeMillis()) {
                active = new Active(type, multiplier, started, ends);
                plugin.getLogger().info("Evento " + type + " restaurado (" + Text.time(active.remainingSeconds()) + " restantes).");
            }
        } catch (NumberFormatException ex) {
            plugin.getLogger().warning("Estado de evento guardado ilegible; se descarta.");
        }
    }

    /** Key/value copy for the storage thread. */
    public Map<String, String> stateSnapshot() {
        Map<String, String> out = new HashMap<>();
        Active current = active;
        if (current != null) {
            out.put("event.type", current.type().name());
            out.put("event.ends", String.valueOf(current.endsAt()));
            out.put("event.started", String.valueOf(current.startedAt()));
            out.put("event.multiplier", String.valueOf(current.multiplier()));
        }
        return out;
    }

    // ── control ──

    public boolean enabled(EventType type) {
        return plugin.getConfig().getBoolean(path(type) + ".enabled", true);
    }

    public long defaultSeconds(EventType type) {
        return Durations.seconds(plugin.getConfig().getString(path(type) + ".duration", "15m"), 900);
    }

    public double defaultMultiplier(EventType type) {
        return plugin.getConfig().getDouble(path(type) + ".multiplier", type == EventType.GENERATOR_UPGRADE ? 1 : 2);
    }

    public String display(EventType type) {
        return plugin.getConfig().getString(path(type) + ".name", Text.pretty(type.name()));
    }

    private static String path(EventType type) {
        return "events.types." + type.name();
    }

    /** Starts (or replaces) an event; seconds/multiplier ≤ 0 use the configured defaults. */
    public void begin(EventType type, long seconds, double multiplier) {
        long duration = seconds > 0 ? seconds : defaultSeconds(type);
        double mult = multiplier > 0 ? multiplier : defaultMultiplier(type);
        long now = System.currentTimeMillis();
        active = new Active(type, mult, now, now + duration * 1000);
        hideBar();
        String name = display(type);
        String description = plugin.getConfig().getString(path(type) + ".description", "");
        for (Player player : Bukkit.getOnlinePlayers()) {
            PlayerData data = plugin.data().get(player);
            if (data.setting(Setting.EVENT_ALERTS)) {
                plugin.msg().send(player, "event-started", "event", name, "time", Text.time(duration),
                        "multiplier", Text.number(mult), "description", description);
                if (data.setting(Setting.SOUNDS)) {
                    Fx.sound(player, plugin.getConfig().getString("events.start-sound", ""));
                }
            }
        }
        plugin.msg().sendTemplate(Bukkit.getConsoleSender(), plugin.msg().raw("event-started"), "event", name,
                "time", Text.time(duration), "multiplier", Text.number(mult), "description", description);
        scheduleAuto();
    }

    /** Ends the running event; returns false when there was none. */
    public boolean end(boolean announce) {
        Active current = active;
        if (current == null) {
            return false;
        }
        active = null;
        hideBar();
        if (announce) {
            String name = display(current.type());
            for (Player player : Bukkit.getOnlinePlayers()) {
                if (plugin.data().get(player).setting(Setting.EVENT_ALERTS)) {
                    plugin.msg().send(player, "event-ended", "event", name);
                }
            }
        }
        return true;
    }

    public Active active() {
        Active current = active;
        return current != null && current.endsAt() > System.currentTimeMillis() ? current : null;
    }

    // ── effects ──

    private double multiplierOf(EventType type) {
        Active current = active();
        return current != null && current.type() == type ? Math.max(0, current.multiplier()) : 1;
    }

    public double sellMultiplier() {
        return multiplierOf(EventType.SELL_MULTIPLIER);
    }

    public double speedMultiplier() {
        return Math.max(0.1, multiplierOf(EventType.GENERATOR_SPEED));
    }

    public double dropMultiplier() {
        return multiplierOf(EventType.DROP_MULTIPLIER);
    }

    /** Tiers to jump during GENERATOR_UPGRADE (the multiplier is read as a number of tiers). */
    public int upgradeSteps() {
        Active current = active();
        return current != null && current.type() == EventType.GENERATOR_UPGRADE ? Math.max(1, (int) Math.round(current.multiplier())) : 0;
    }

    public boolean mixedUp() {
        Active current = active();
        return current != null && current.type() == EventType.MIXED_UP;
    }

    // ── ticking ──

    private void tick() {
        Active current = active;
        if (current != null && current.endsAt() <= System.currentTimeMillis()) {
            end(true);
            current = null;
        }
        if (current != null) {
            updateBar(current);
        } else {
            autoStart();
        }
    }

    private void autoStart() {
        ConfigurationSection auto = plugin.getConfig().getConfigurationSection("events.auto");
        if (auto == null || !auto.getBoolean("enabled", false) || System.currentTimeMillis() < nextAuto) {
            return;
        }
        if (Bukkit.getOnlinePlayers().size() < auto.getInt("min-players", 1)) {
            scheduleAuto();
            return;
        }
        List<EventType> pool = new ArrayList<>();
        for (String name : auto.getStringList("types")) {
            EventType type = EventType.parse(name);
            if (type != null && enabled(type)) {
                pool.add(type);
            }
        }
        if (pool.isEmpty()) {
            scheduleAuto();
            return;
        }
        begin(pool.get(ThreadLocalRandom.current().nextInt(pool.size())), 0, 0);
    }

    private void updateBar(Active current) {
        if (!plugin.getConfig().getBoolean("events.bossbar.enabled", true)) {
            hideBar();
            return;
        }
        String title = Messages.apply(plugin.getConfig().getString("events.bossbar.title", "%event% %time%"),
                "event", display(current.type()), "time", Text.time(current.remainingSeconds()),
                "multiplier", Text.number(current.multiplier()));
        BossBar.Color color = color(plugin.getConfig().getString(path(current.type()) + ".bossbar-color", "YELLOW"));
        if (bar == null) {
            bar = BossBar.bossBar(Text.parse(title), current.progress(), color, BossBar.Overlay.PROGRESS);
        } else {
            bar.name(Text.parse(title));
            bar.progress(current.progress());
            bar.color(color);
        }
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (plugin.data().get(player).setting(Setting.EVENT_BOSSBAR)) {
                player.showBossBar(bar);
            } else {
                player.hideBossBar(bar);
            }
        }
    }

    private void hideBar() {
        if (bar == null) {
            return;
        }
        for (Player player : Bukkit.getOnlinePlayers()) {
            player.hideBossBar(bar);
        }
        bar = null;
    }

    private static BossBar.Color color(String name) {
        try {
            return BossBar.Color.valueOf(name.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            return BossBar.Color.YELLOW;
        }
    }
}
