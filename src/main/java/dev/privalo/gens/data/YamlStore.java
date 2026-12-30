package dev.privalo.gens.data;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Logger;

/**
 * YAML backend: one file per player (players/&lt;uuid&gt;.yml), generators.yml and state.yml.
 * Every file is written to a temporary sibling first and then moved over the old one (atomic move where the
 * file system supports it), so an interrupted write never leaves a truncated file behind.
 */
public final class YamlStore implements DataStore {

    private final File folder;
    private final File playersFolder;
    private final File generatorsFile;
    private final File stateFile;
    private final Logger logger;
    /** Copy of generators.yml kept by the storage thread so each save only rewrites one file. */
    private final Map<String, GenRecord> generators = new LinkedHashMap<>();

    public YamlStore(File folder, Logger logger) {
        this.folder = folder;
        this.playersFolder = new File(folder, "players");
        this.generatorsFile = new File(folder, "generators.yml");
        this.stateFile = new File(folder, "state.yml");
        this.logger = logger;
    }

    @Override
    public void open() throws IOException {
        Files.createDirectories(playersFolder.toPath());
        Files.createDirectories(folder.toPath());
    }

    @Override
    public PlayerData.Record loadPlayer(UUID uuid) {
        File file = new File(playersFolder, uuid + ".yml");
        return file.isFile() ? player(uuid, read(file)) : null;
    }

    @Override
    public List<PlayerData.Record> loadAllPlayers() {
        List<PlayerData.Record> out = new ArrayList<>();
        File[] files = playersFolder.listFiles((dir, name) -> name.endsWith(".yml"));
        if (files == null) {
            return out;
        }
        for (File file : files) {
            try {
                UUID uuid = UUID.fromString(file.getName().substring(0, file.getName().length() - 4));
                out.add(player(uuid, read(file)));
            } catch (IllegalArgumentException ex) {
                logger.fine("Archivo de jugador ignorado: " + file.getName());
            }
        }
        return out;
    }

    private static PlayerData.Record player(UUID uuid, YamlConfiguration yaml) {
        return new PlayerData.Record(uuid, yaml.getString("name", "?"), yaml.getLong("tokens"), yaml.getInt("extra-slots"),
                yaml.getDouble("multiplier"), yaml.getBoolean("starter-given"), yaml.getInt("highest-tier"),
                yaml.getDouble("total-sold"), yaml.getString("settings", ""), yaml.getInt("prestige"));
    }

    @Override
    public void savePlayers(Collection<PlayerData.Record> records) throws IOException {
        for (PlayerData.Record r : records) {
            YamlConfiguration yaml = new YamlConfiguration();
            yaml.set("name", r.name());
            yaml.set("tokens", r.tokens());
            yaml.set("extra-slots", r.extraSlots());
            yaml.set("multiplier", r.multiplier());
            yaml.set("starter-given", r.starterGiven());
            yaml.set("highest-tier", r.highestTier());
            yaml.set("total-sold", r.totalSold());
            yaml.set("settings", r.settings());
            yaml.set("prestige", r.prestige());
            write(new File(playersFolder, r.uuid() + ".yml"), yaml);
        }
    }

    @Override
    public List<GenRecord> loadGenerators() {
        generators.clear();
        if (!generatorsFile.isFile()) {
            return new ArrayList<>();
        }
        YamlConfiguration yaml = read(generatorsFile);
        ConfigurationSection root = yaml.getConfigurationSection("generators");
        if (root != null) {
            for (String key : root.getKeys(false)) {
                ConfigurationSection s = root.getConfigurationSection(key);
                if (s == null) {
                    continue;
                }
                try {
                    GenRecord record = new GenRecord(s.getString("world", ""), s.getInt("x"), s.getInt("y"), s.getInt("z"),
                            UUID.fromString(s.getString("owner", "")), s.getString("tier", ""), s.getBoolean("corrupted"),
                            s.getLong("placed-at"), s.getString("stored", ""), s.getInt("level"), s.getString("mode", "AUTO"));
                    generators.put(record.id(), record);
                } catch (IllegalArgumentException ex) {
                    logger.warning("Generador '" + key + "' ignorado en generators.yml: dueño con UUID inválido.");
                }
            }
        }
        return new ArrayList<>(generators.values());
    }

    @Override
    public void saveGenerators(Collection<GenRecord> changed, Collection<String> removed) throws IOException {
        if (changed.isEmpty() && removed.isEmpty()) {
            return;
        }
        for (String id : removed) {
            generators.remove(id);
        }
        for (GenRecord record : changed) {
            generators.put(record.id(), record);
        }
        YamlConfiguration yaml = new YamlConfiguration();
        int index = 0;
        for (GenRecord g : generators.values()) {
            String path = "generators.g" + (index++);
            yaml.set(path + ".world", g.world());
            yaml.set(path + ".x", g.x());
            yaml.set(path + ".y", g.y());
            yaml.set(path + ".z", g.z());
            yaml.set(path + ".owner", g.owner().toString());
            yaml.set(path + ".tier", g.tier());
            yaml.set(path + ".corrupted", g.corrupted());
            yaml.set(path + ".placed-at", g.placedAt());
            yaml.set(path + ".stored", g.stored());
            yaml.set(path + ".level", g.level());
            yaml.set(path + ".mode", g.mode());
        }
        write(generatorsFile, yaml);
    }

    @Override
    public Map<String, String> loadState() {
        Map<String, String> out = new HashMap<>();
        if (stateFile.isFile()) {
            YamlConfiguration yaml = read(stateFile);
            for (String key : yaml.getKeys(false)) {
                out.put(key, yaml.getString(key, ""));
            }
        }
        return out;
    }

    @Override
    public void saveState(Map<String, String> state) throws IOException {
        YamlConfiguration yaml = new YamlConfiguration();
        state.forEach(yaml::set);
        write(stateFile, yaml);
    }

    private YamlConfiguration read(File file) {
        YamlConfiguration yaml = new YamlConfiguration();
        try {
            yaml.load(file);
        } catch (IOException | InvalidConfigurationException ex) {
            logger.severe("No se pudo leer " + file.getName() + " (" + ex.getMessage() + ").");
        }
        return yaml;
    }

    /** Temp file + atomic move: readers never see a half-written file. */
    private static void write(File target, YamlConfiguration yaml) throws IOException {
        Path path = target.toPath();
        Path temp = path.resolveSibling(target.getName() + ".tmp");
        Files.writeString(temp, yaml.saveToString(), StandardCharsets.UTF_8);
        try {
            Files.move(temp, path, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException ex) {
            Files.move(temp, path, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    @Override
    public void close() {
        generators.clear();
    }

    @Override
    public String name() {
        return "YAML";
    }
}
