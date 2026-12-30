package dev.privalo.gens.data;

import java.io.File;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Logger;

/**
 * SQLite backend (the driver ships with Paper). WAL journal, one connection owned by the storage thread,
 * and every batch written inside a transaction so a crash never leaves half-written data.
 */
public final class SqliteStore implements DataStore {

    private final File file;
    private final Logger logger;
    private Connection connection;

    public SqliteStore(File file, Logger logger) {
        this.file = file;
        this.logger = logger;
    }

    @Override
    public void open() throws Exception {
        Class.forName("org.sqlite.JDBC");
        File parent = file.getParentFile();
        if (parent != null && !parent.isDirectory() && !parent.mkdirs()) {
            throw new IllegalStateException("No se pudo crear " + parent);
        }
        connection = DriverManager.getConnection("jdbc:sqlite:" + file.getAbsolutePath());
        try (Statement st = connection.createStatement()) {
            st.execute("PRAGMA journal_mode=WAL");
            st.execute("PRAGMA synchronous=NORMAL");
            st.execute("CREATE TABLE IF NOT EXISTS players (uuid TEXT PRIMARY KEY, name TEXT, tokens INTEGER, extra_slots INTEGER,"
                    + " multiplier REAL, starter INTEGER, highest_tier INTEGER, total_sold REAL, settings TEXT, prestige INTEGER DEFAULT 0)");
            st.execute("CREATE TABLE IF NOT EXISTS generators (id TEXT PRIMARY KEY, world TEXT, x INTEGER, y INTEGER, z INTEGER,"
                    + " owner TEXT, tier TEXT, corrupted INTEGER, placed_at INTEGER, stored TEXT, level INTEGER DEFAULT 0,"
                    + " mode TEXT DEFAULT 'AUTO')");
            st.execute("CREATE INDEX IF NOT EXISTS idx_generators_owner ON generators(owner)");
            st.execute("CREATE TABLE IF NOT EXISTS state (k TEXT PRIMARY KEY, v TEXT)");
        }
        // databases created by earlier builds lack these columns
        addColumn("generators", "level", "INTEGER DEFAULT 0");
        addColumn("generators", "mode", "TEXT DEFAULT 'AUTO'");
        addColumn("players", "prestige", "INTEGER DEFAULT 0");
    }

    private void addColumn(String table, String column, String type) throws SQLException {
        try (Statement st = connection.createStatement(); ResultSet rs = st.executeQuery("PRAGMA table_info(" + table + ")")) {
            while (rs.next()) {
                if (rs.getString("name").equalsIgnoreCase(column)) {
                    return;
                }
            }
        }
        try (Statement st = connection.createStatement()) {
            st.execute("ALTER TABLE " + table + " ADD COLUMN " + column + " " + type);
            logger.info("SQLite: columna " + table + "." + column + " añadida.");
        }
    }

    @Override
    public PlayerData.Record loadPlayer(UUID uuid) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement("SELECT * FROM players WHERE uuid = ?")) {
            ps.setString(1, uuid.toString());
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? player(rs) : null;
            }
        }
    }

    @Override
    public List<PlayerData.Record> loadAllPlayers() throws SQLException {
        List<PlayerData.Record> out = new ArrayList<>();
        try (Statement st = connection.createStatement(); ResultSet rs = st.executeQuery("SELECT * FROM players")) {
            while (rs.next()) {
                PlayerData.Record record = player(rs);
                if (record != null) {
                    out.add(record);
                }
            }
        }
        return out;
    }

    private static PlayerData.Record player(ResultSet rs) throws SQLException {
        UUID uuid;
        try {
            uuid = UUID.fromString(rs.getString("uuid"));
        } catch (IllegalArgumentException ex) {
            return null;
        }
        return new PlayerData.Record(uuid, rs.getString("name"), rs.getLong("tokens"), rs.getInt("extra_slots"),
                rs.getDouble("multiplier"), rs.getInt("starter") != 0, rs.getInt("highest_tier"),
                rs.getDouble("total_sold"), rs.getString("settings"), rs.getInt("prestige"));
    }

    @Override
    public void savePlayers(Collection<PlayerData.Record> records) throws SQLException {
        if (records.isEmpty()) {
            return;
        }
        transaction(() -> {
            try (PreparedStatement ps = connection.prepareStatement("INSERT INTO players (uuid, name, tokens, extra_slots,"
                    + " multiplier, starter, highest_tier, total_sold, settings, prestige) VALUES (?,?,?,?,?,?,?,?,?,?)"
                    + " ON CONFLICT(uuid) DO UPDATE SET name=excluded.name, tokens=excluded.tokens,"
                    + " extra_slots=excluded.extra_slots, multiplier=excluded.multiplier, starter=excluded.starter,"
                    + " highest_tier=excluded.highest_tier, total_sold=excluded.total_sold, settings=excluded.settings,"
                    + " prestige=excluded.prestige")) {
                for (PlayerData.Record r : records) {
                    ps.setString(1, r.uuid().toString());
                    ps.setString(2, r.name());
                    ps.setLong(3, r.tokens());
                    ps.setInt(4, r.extraSlots());
                    ps.setDouble(5, r.multiplier());
                    ps.setInt(6, r.starterGiven() ? 1 : 0);
                    ps.setInt(7, r.highestTier());
                    ps.setDouble(8, r.totalSold());
                    ps.setString(9, r.settings());
                    ps.setInt(10, r.prestige());
                    ps.addBatch();
                }
                ps.executeBatch();
            }
        });
    }

    @Override
    public List<GenRecord> loadGenerators() throws SQLException {
        List<GenRecord> out = new ArrayList<>();
        try (Statement st = connection.createStatement(); ResultSet rs = st.executeQuery("SELECT * FROM generators")) {
            while (rs.next()) {
                try {
                    out.add(new GenRecord(rs.getString("world"), rs.getInt("x"), rs.getInt("y"), rs.getInt("z"),
                            UUID.fromString(rs.getString("owner")), rs.getString("tier"), rs.getInt("corrupted") != 0,
                            rs.getLong("placed_at"), rs.getString("stored"), rs.getInt("level"), rs.getString("mode")));
                } catch (IllegalArgumentException ex) {
                    logger.warning("Generador " + rs.getString("id") + " ignorado: dueño con UUID inválido.");
                }
            }
        }
        return out;
    }

    @Override
    public void saveGenerators(Collection<GenRecord> changed, Collection<String> removed) throws SQLException {
        if (changed.isEmpty() && removed.isEmpty()) {
            return;
        }
        transaction(() -> {
            try (PreparedStatement del = connection.prepareStatement("DELETE FROM generators WHERE id = ?");
                 PreparedStatement up = connection.prepareStatement("INSERT INTO generators (id, world, x, y, z, owner, tier,"
                         + " corrupted, placed_at, stored, level, mode) VALUES (?,?,?,?,?,?,?,?,?,?,?,?) ON CONFLICT(id) DO UPDATE SET"
                         + " owner=excluded.owner, tier=excluded.tier, corrupted=excluded.corrupted,"
                         + " placed_at=excluded.placed_at, stored=excluded.stored, level=excluded.level, mode=excluded.mode")) {
                for (String id : removed) {
                    del.setString(1, id);
                    del.addBatch();
                }
                del.executeBatch();
                for (GenRecord g : changed) {
                    up.setString(1, g.id());
                    up.setString(2, g.world());
                    up.setInt(3, g.x());
                    up.setInt(4, g.y());
                    up.setInt(5, g.z());
                    up.setString(6, g.owner().toString());
                    up.setString(7, g.tier());
                    up.setInt(8, g.corrupted() ? 1 : 0);
                    up.setLong(9, g.placedAt());
                    up.setString(10, g.stored());
                    up.setInt(11, g.level());
                    up.setString(12, g.mode());
                    up.addBatch();
                }
                up.executeBatch();
            }
        });
    }

    @Override
    public Map<String, String> loadState() throws SQLException {
        Map<String, String> out = new HashMap<>();
        try (Statement st = connection.createStatement(); ResultSet rs = st.executeQuery("SELECT k, v FROM state")) {
            while (rs.next()) {
                out.put(rs.getString(1), rs.getString(2));
            }
        }
        return out;
    }

    @Override
    public void saveState(Map<String, String> state) throws SQLException {
        transaction(() -> {
            try (Statement st = connection.createStatement()) {
                st.executeUpdate("DELETE FROM state");
            }
            try (PreparedStatement ps = connection.prepareStatement("INSERT INTO state (k, v) VALUES (?, ?)")) {
                for (Map.Entry<String, String> entry : state.entrySet()) {
                    ps.setString(1, entry.getKey());
                    ps.setString(2, entry.getValue());
                    ps.addBatch();
                }
                ps.executeBatch();
            }
        });
    }

    private interface SqlWork {
        void run() throws SQLException;
    }

    private void transaction(SqlWork work) throws SQLException {
        boolean auto = connection.getAutoCommit();
        connection.setAutoCommit(false);
        try {
            work.run();
            connection.commit();
        } catch (SQLException | RuntimeException ex) {
            connection.rollback();
            throw ex;
        } finally {
            connection.setAutoCommit(auto);
        }
    }

    @Override
    public void close() {
        if (connection == null) {
            return;
        }
        try (Statement st = connection.createStatement()) {
            st.execute("PRAGMA wal_checkpoint(TRUNCATE)");
        } catch (SQLException ex) {
            logger.fine("Checkpoint WAL omitido: " + ex.getMessage());
        }
        try {
            connection.close();
        } catch (SQLException ex) {
            logger.warning("No se pudo cerrar la base de datos SQLite: " + ex.getMessage());
        }
        connection = null;
    }

    @Override
    public String name() {
        return "SQLite";
    }
}
