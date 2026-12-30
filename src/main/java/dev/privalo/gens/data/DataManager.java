package dev.privalo.gens.data;

import dev.privalo.gens.RadiantGens;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.logging.Level;

/**
 * Owns the storage backend and the player cache.
 *
 * <p>All reads and writes run on ONE dedicated thread, in submission order. That is what protects against
 * fast quit/join: the save queued on quit always runs before the load queued by the next login, and a player
 * whose data is still cached (save pending) simply gets the cached object back, so stale data can never
 * overwrite newer data. Saves receive immutable snapshots taken on the main thread.</p>
 */
public final class DataManager implements Listener {

    private final RadiantGens plugin;
    private final Map<UUID, PlayerData> cache = new ConcurrentHashMap<>();
    /** Players whose quit-save is queued; their data stays cached until it is written. */
    private final Map<UUID, Integer> pendingUnload = new ConcurrentHashMap<>();
    private ExecutorService io;
    private DataStore store;
    private BukkitTask autosave;

    public DataManager(RadiantGens plugin) {
        this.plugin = plugin;
    }

    /** Opens the configured backend (falls back to YAML if SQLite cannot be opened). */
    public void open() {
        io = Executors.newSingleThreadExecutor(runnable -> {
            Thread thread = new Thread(runnable, "RadiantGens-IO");
            thread.setDaemon(false);
            return thread;
        });
        String type = plugin.getConfig().getString("storage.type", "sqlite").toLowerCase(Locale.ROOT);
        File folder = plugin.getDataFolder();
        store = type.equals("yaml") ? new YamlStore(new File(folder, "data"), plugin.getLogger())
                : new SqliteStore(new File(folder, plugin.getConfig().getString("storage.sqlite-file", "data.db")), plugin.getLogger());
        try {
            call(() -> {
                store.open();
                return null;
            });
        } catch (Exception ex) {
            plugin.getLogger().log(Level.SEVERE, "No se pudo abrir " + store.name() + "; se usa YAML como respaldo.", ex);
            store = new YamlStore(new File(folder, "data"), plugin.getLogger());
            try {
                call(() -> {
                    store.open();
                    return null;
                });
            } catch (Exception again) {
                plugin.getLogger().log(Level.SEVERE, "Tampoco se pudo abrir el almacenamiento YAML.", again);
            }
        }
        plugin.getLogger().info("Almacenamiento: " + store.name() + ".");
    }

    public String storeName() {
        return store == null ? "?" : store.name();
    }

    /** Runs a task on the storage thread and waits for it (startup only). */
    public <T> T call(java.util.concurrent.Callable<T> task) throws Exception {
        Future<T> future = io.submit(task);
        return future.get(30, TimeUnit.SECONDS);
    }

    public List<GenRecord> loadGenerators() {
        try {
            return call(store::loadGenerators);
        } catch (Exception ex) {
            plugin.getLogger().log(Level.SEVERE, "No se pudieron cargar los generadores.", ex);
            return new ArrayList<>();
        }
    }

    public Map<String, String> loadState() {
        try {
            return call(store::loadState);
        } catch (Exception ex) {
            plugin.getLogger().log(Level.WARNING, "No se pudo cargar el estado guardado.", ex);
            return Map.of();
        }
    }

    public void startAutosave() {
        if (autosave != null) {
            autosave.cancel();
        }
        long ticks = dev.privalo.gens.util.Durations.ticks(plugin.getConfig().getString("storage.autosave", "2m"), 2400);
        autosave = Bukkit.getScheduler().runTaskTimer(plugin, this::flush, ticks, ticks);
    }

    // ── players ──

    /** Cached data of an online (or recently online) player; null only if loading failed. */
    public PlayerData get(UUID uuid) {
        return cache.get(uuid);
    }

    /** Data of an online player, created on the fly if the async login load was skipped. */
    public PlayerData get(Player player) {
        return cache.computeIfAbsent(player.getUniqueId(), uuid -> {
            PlayerData data = new PlayerData(uuid, player.getName());
            data.markDirty();
            return data;
        });
    }

    public Collection<PlayerData> cached() {
        return cache.values();
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPreLogin(AsyncPlayerPreLoginEvent event) {
        if (event.getLoginResult() != AsyncPlayerPreLoginEvent.Result.ALLOWED) {
            return;
        }
        UUID uuid = event.getUniqueId();
        if (cache.containsKey(uuid)) {
            pendingUnload.remove(uuid);
            return;
        }
        try {
            PlayerData.Record record = io.submit(() -> store.loadPlayer(uuid)).get(10, TimeUnit.SECONDS);
            PlayerData data = record == null ? new PlayerData(uuid, event.getName()) : PlayerData.of(record);
            data.setName(event.getName());
            cache.putIfAbsent(uuid, data);
            pendingUnload.remove(uuid);
        } catch (Exception ex) {
            plugin.getLogger().log(Level.WARNING, "No se pudieron cargar los datos de " + event.getName()
                    + "; se crean al entrar y se guardarán normalmente.", ex);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onJoin(PlayerJoinEvent event) {
        get(event.getPlayer()).setName(event.getPlayer().getName());
        pendingUnload.remove(event.getPlayer().getUniqueId());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        PlayerData data = cache.get(uuid);
        if (data == null) {
            return;
        }
        plugin.sell().flush(event.getPlayer());
        PlayerData.Record snapshot = data.snapshot();
        data.clean();
        int ticket = pendingUnload.merge(uuid, 1, Integer::sum);
        io.execute(() -> {
            savePlayersNow(List.of(snapshot));
            sync(() -> unloadIfGone(uuid, ticket));
        });
    }

    /** Drops cached data after its save, unless the player came back (or quit again) in the meantime. */
    private void unloadIfGone(UUID uuid, int ticket) {
        Integer current = pendingUnload.get(uuid);
        if (current == null || current != ticket || Bukkit.getPlayer(uuid) != null) {
            return;
        }
        PlayerData data = cache.get(uuid);
        if (data != null && data.dirty()) {
            // changed after the quit snapshot (late auto-sell payout, admin edit): save again, then retry
            PlayerData.Record snapshot = data.snapshot();
            data.clean();
            io.execute(() -> {
                savePlayersNow(List.of(snapshot));
                sync(() -> unloadIfGone(uuid, ticket));
            });
            return;
        }
        pendingUnload.remove(uuid);
        cache.remove(uuid);
    }

    /**
     * Runs {@code action} with the data of any player (online or offline) on the main thread, then saves it.
     * Offline data is loaded on the storage thread first.
     */
    public void edit(UUID uuid, String name, Consumer<PlayerData> action) {
        PlayerData cached = cache.get(uuid);
        if (cached != null) {
            action.accept(cached);
            return;
        }
        io.execute(() -> {
            PlayerData.Record record;
            try {
                record = store.loadPlayer(uuid);
            } catch (Exception ex) {
                plugin.getLogger().log(Level.WARNING, "No se pudieron leer los datos de " + name, ex);
                return;
            }
            sync(() -> {
                PlayerData now = cache.get(uuid);
                PlayerData data = now != null ? now : (record == null ? new PlayerData(uuid, name) : PlayerData.of(record));
                action.accept(data);
                if (now == null) {
                    PlayerData.Record snapshot = data.snapshot();
                    io.execute(() -> savePlayersNow(List.of(snapshot)));
                }
            });
        });
    }

    /** Loads every stored player on the storage thread and hands the list to the main thread. */
    public void allPlayers(Consumer<List<PlayerData.Record>> callback) {
        io.execute(() -> {
            List<PlayerData.Record> records;
            try {
                records = store.loadAllPlayers();
            } catch (Exception ex) {
                plugin.getLogger().log(Level.WARNING, "No se pudo leer la lista de jugadores.", ex);
                records = new ArrayList<>();
            }
            List<PlayerData.Record> result = records;
            sync(() -> callback.accept(result));
        });
    }

    /** Hands work back to the main thread; ignored once the plugin is disabling (final flush runs inline). */
    private void sync(Runnable task) {
        if (!plugin.isEnabled()) {
            return;
        }
        try {
            Bukkit.getScheduler().runTask(plugin, task);
        } catch (IllegalStateException ex) {
            plugin.getLogger().fine("Tarea descartada durante el apagado: " + ex.getMessage());
        }
    }

    private void savePlayersNow(Collection<PlayerData.Record> records) {
        try {
            store.savePlayers(records);
        } catch (Exception ex) {
            plugin.getLogger().log(Level.SEVERE, "Error guardando " + records.size() + " jugador(es).", ex);
        }
    }

    // ── flushing ──

    /** Queues every pending change (dirty players, generator changes, state). Main thread. */
    public void flush() {
        List<PlayerData.Record> players = new ArrayList<>();
        for (PlayerData data : cache.values()) {
            if (data.dirty()) {
                players.add(data.snapshot());
                data.clean();
            }
        }
        dev.privalo.gens.gen.GeneratorManager.Changes changes = plugin.generators().drainChanges();
        Map<String, String> state = plugin.events().stateSnapshot();
        io.execute(() -> {
            savePlayersNow(players);
            try {
                store.saveGenerators(changes.changed(), changes.removed());
            } catch (Exception ex) {
                plugin.getLogger().log(Level.SEVERE, "Error guardando generadores; se reintentará en el próximo guardado.", ex);
                sync(() -> plugin.generators().requeue(changes));
            }
            try {
                store.saveState(state);
            } catch (Exception ex) {
                plugin.getLogger().log(Level.WARNING, "Error guardando el estado de eventos.", ex);
            }
        });
    }

    /** Final synchronous flush on disable: queues everything and waits for the storage thread to finish. */
    public void shutdown() {
        if (autosave != null) {
            autosave.cancel();
            autosave = null;
        }
        if (io == null) {
            return;
        }
        for (PlayerData data : cache.values()) {
            data.markDirty();
        }
        List<PlayerData.Record> players = new ArrayList<>();
        for (PlayerData data : cache.values()) {
            players.add(data.snapshot());
            data.clean();
        }
        dev.privalo.gens.gen.GeneratorManager.Changes changes = plugin.generators().drainChanges();
        Map<String, String> state = plugin.events().stateSnapshot();
        io.execute(() -> {
            savePlayersNow(players);
            try {
                store.saveGenerators(changes.changed(), changes.removed());
                store.saveState(state);
            } catch (Exception ex) {
                plugin.getLogger().log(Level.SEVERE, "Error en el guardado final.", ex);
            }
            store.close();
        });
        io.shutdown();
        try {
            if (!io.awaitTermination(30, TimeUnit.SECONDS)) {
                plugin.getLogger().severe("El guardado final tardó más de 30 s; puede haberse perdido el último cambio.");
                io.shutdownNow();
            }
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            io.shutdownNow();
        }
        cache.clear();
        pendingUnload.clear();
    }
}
