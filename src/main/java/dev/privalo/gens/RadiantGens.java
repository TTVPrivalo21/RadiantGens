package dev.privalo.gens;

import dev.privalo.gens.command.GensCommand;
import dev.privalo.gens.command.HoeCommand;
import dev.privalo.gens.command.SellCommand;
import dev.privalo.gens.data.DataManager;
import dev.privalo.gens.economy.SellService;
import dev.privalo.gens.economy.SellwandManager;
import dev.privalo.gens.economy.TokenShop;
import dev.privalo.gens.event.EventManager;
import dev.privalo.gens.gen.GenActions;
import dev.privalo.gens.gen.GenRegistry;
import dev.privalo.gens.gen.GenerationTask;
import dev.privalo.gens.gen.GeneratorListener;
import dev.privalo.gens.gen.GeneratorManager;
import dev.privalo.gens.gui.MenuManager;
import dev.privalo.gens.hoe.HoeListener;
import dev.privalo.gens.hoe.HoeManager;
import dev.privalo.gens.hook.Protection;
import dev.privalo.gens.hook.ShopHook;
import dev.privalo.gens.hook.VaultHook;
import dev.privalo.gens.update.UpdateChecker;
import dev.privalo.gens.update.Versions;
import dev.privalo.gens.util.ConfigFile;
import dev.privalo.gens.util.Keys;
import dev.privalo.gens.util.Messages;
import org.bukkit.Bukkit;
import org.bukkit.command.PluginCommand;
import org.bukkit.command.TabExecutor;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.PluginManager;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/** RadiantGens: tycoon generators, sellwands, auto-sell and upgradable harvester hoes. */
public final class RadiantGens extends JavaPlugin implements Listener {

    private final Messages messages = new Messages();
    private final ConfigFile configFile = new ConfigFile(this, "config.yml");
    private final ConfigFile gensFile = new ConfigFile(this, "gens.yml");
    private final ConfigFile hoesFile = new ConfigFile(this, "hoes.yml");
    private final ConfigFile worthFile = new ConfigFile(this, "worth.yml");
    private final ConfigFile guiFile = new ConfigFile(this, "gui.yml");
    private final ConfigFile sellwandsFile = new ConfigFile(this, "sellwands.yml");

    private Keys keys;
    private DataManager data;
    private GenRegistry registry;
    private GeneratorManager generators;
    private GenerationTask generation;
    private GenActions actions;
    private GeneratorListener generatorListener;
    private EventManager events;
    private VaultHook vault;
    private ShopHook shops;
    private Protection protection;
    private SellService sell;
    private SellwandManager sellwands;
    private TokenShop tokenShop;
    private HoeManager hoes;
    private MenuManager menus;
    private UpdateChecker updates;
    private boolean placeholders;

    @Override
    public void onEnable() {
        loadFiles();
        checkVersion();
        keys = new Keys(this);
        vault = new VaultHook();
        shops = new ShopHook();
        protection = new Protection(this);
        registry = new GenRegistry(this);
        registry.load();
        data = new DataManager(this);
        data.open();
        events = new EventManager(this);
        events.restore(data.loadState());
        generators = new GeneratorManager(this);
        generators.load(data.loadGenerators());
        generation = new GenerationTask(this);
        actions = new GenActions(this);
        sell = new SellService(this);
        sellwands = new SellwandManager(this);
        tokenShop = new TokenShop(this);
        hoes = new HoeManager(this);
        menus = new MenuManager(this);
        updates = new UpdateChecker(this);
        generatorListener = new GeneratorListener(this);

        // hooks load after every plugin is enabled (Vault economies register late)
        Bukkit.getScheduler().runTask(this, this::setupHooks);

        PluginManager pm = getServer().getPluginManager();
        pm.registerEvents(data, this);
        pm.registerEvents(generatorListener, this);
        dev.privalo.gens.hoe.PlacedCrops placedCrops = new dev.privalo.gens.hoe.PlacedCrops(this);
        pm.registerEvents(placedCrops, this);
        pm.registerEvents(new HoeListener(this, placedCrops), this);
        pm.registerEvents(sellwands, this);
        pm.registerEvents(menus, this);
        pm.registerEvents(updates, this);
        pm.registerEvents(this, this);

        command("gens", new GensCommand(this));
        command("hoe", new HoeCommand(this));
        command("sell", new SellCommand(this));

        sell.load();
        generation.start();
        events.start();
        hoes.start();
        data.startAutosave();
        updates.check();
        getLogger().info("RadiantGens " + getPluginMeta().getVersion() + " activado.");
    }

    @Override
    public void onDisable() {
        if (menus != null) {
            menus.closeAll();
        }
        if (generation != null) {
            generation.stop();
        }
        if (hoes != null) {
            hoes.stop();
        }
        if (sell != null) {
            sell.stop();
        }
        if (events != null) {
            events.stopTicker();
        }
        if (data != null && generators != null && events != null) {
            data.shutdown();
        }
    }

    private void loadFiles() {
        configFile.load();
        gensFile.load();
        hoesFile.load();
        worthFile.load();
        guiFile.load();
        sellwandsFile.load();
        messages.load(configFile.get());
    }

    private void setupHooks() {
        vault.setup(getLogger());
        shops.setup(getLogger());
        protection.setup();
        if (getConfig().getBoolean("hooks.placeholderapi", true) && Bukkit.getPluginManager().isPluginEnabled("PlaceholderAPI")) {
            try {
                placeholders = new dev.privalo.gens.hook.GensExpansion(this).register();
                getLogger().info("PlaceholderAPI detectado: placeholders %radiantgens_*% registrados.");
            } catch (LinkageError ex) {
                getLogger().warning("No se pudo registrar la expansión de PlaceholderAPI: " + ex.getMessage());
            }
        }
    }

    private void command(String name, TabExecutor executor) {
        PluginCommand command = getCommand(name);
        if (command == null) {
            getLogger().severe("El comando /" + name + " falta en plugin.yml.");
            return;
        }
        command.setExecutor(executor);
        command.setTabCompleter(executor);
    }

    /** /gens admin reload: every file, tiers, prices, tasks and the update check. Returns the time taken. */
    public long reload() {
        long start = System.currentTimeMillis();
        loadFiles();
        registry.load();
        generators.resolveTiers();
        sell.load();
        generation.start();
        events.start();
        hoes.start();
        data.startAutosave();
        vault.setup(getLogger());
        shops.setup(getLogger());
        protection.setup();
        updates.check();
        return System.currentTimeMillis() - start;
    }

    /**
     * Compares the jar version with plugins/RadiantGens/.last-version, prints the first install, the update
     * "previous -> new" or a DOWNGRADE warning when it changed, and only then rewrites the file.
     */
    private void checkVersion() {
        String current = getPluginMeta().getVersion();
        File file = new File(getDataFolder(), ".last-version");
        try {
            Files.createDirectories(getDataFolder().toPath());
            if (!file.isFile()) {
                getLogger().info("RadiantGens " + current + " instalado por primera vez.");
            } else {
                String previous = Files.readString(file.toPath(), StandardCharsets.UTF_8).trim();
                if (previous.equals(current)) {
                    return;
                }
                String direction = Versions.compare(previous, current) > 0 ? "DOWNGRADE" : "ACTUALIZACIÓN";
                getLogger().warning("============================================================");
                getLogger().warning(" RadiantGens " + direction + " detectada: " + (previous.isEmpty() ? "desconocida" : previous) + " -> " + current);
                getLogger().warning(" Revisa el README. Las claves nuevas usan su valor por defecto");
                getLogger().warning(" y se añaden automáticamente a tus archivos .yml.");
                getLogger().warning("============================================================");
            }
            Files.writeString(file.toPath(), current, StandardCharsets.UTF_8);
        } catch (IOException ex) {
            getLogger().warning("No se pudo leer/escribir .last-version: " + ex.getMessage());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        sellwands.forget(event.getPlayer().getUniqueId());
        generatorListener.forget(event.getPlayer().getUniqueId());
    }

    // ── config ──

    @Override
    public FileConfiguration getConfig() {
        return configFile.get();
    }

    @Override
    public void reloadConfig() {
        configFile.load();
        messages.load(configFile.get());
    }

    @Override
    public void saveConfig() {
        configFile.save();
    }

    @Override
    public void saveDefaultConfig() {
        if (!new File(getDataFolder(), "config.yml").isFile()) {
            saveResource("config.yml", false);
        }
    }

    /** Text from gui.yml (the path itself when missing). */
    public String guiText(String path) {
        return guiFile.get().getString(path, path);
    }

    /** Money text: "$1.2K" (or the Vault format when economy.use-vault-format is true). */
    public String money(double amount) {
        return GenerationTask.money(this, amount);
    }

    // ── accessors ──

    public Messages msg() {
        return messages;
    }

    public ConfigFile gensFile() {
        return gensFile;
    }

    public ConfigFile hoesFile() {
        return hoesFile;
    }

    public ConfigFile worthFile() {
        return worthFile;
    }

    public ConfigFile guiFile() {
        return guiFile;
    }

    public ConfigFile sellwandsFile() {
        return sellwandsFile;
    }

    public Keys keys() {
        return keys;
    }

    public DataManager data() {
        return data;
    }

    public GenRegistry registry() {
        return registry;
    }

    public GeneratorManager generators() {
        return generators;
    }

    public GenActions actions() {
        return actions;
    }

    public EventManager events() {
        return events;
    }

    public VaultHook vault() {
        return vault;
    }

    public ShopHook shops() {
        return shops;
    }

    public Protection protection() {
        return protection;
    }

    public SellService sell() {
        return sell;
    }

    public SellwandManager sellwands() {
        return sellwands;
    }

    public TokenShop tokenShop() {
        return tokenShop;
    }

    public HoeManager hoes() {
        return hoes;
    }

    public MenuManager menus() {
        return menus;
    }

    public boolean placeholders() {
        return placeholders;
    }
}
