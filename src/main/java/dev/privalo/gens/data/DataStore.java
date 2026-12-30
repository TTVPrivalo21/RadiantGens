package dev.privalo.gens.data;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Persistence backend. Every method is called from the single storage thread of {@link DataManager}
 * (except {@link #open()} / {@link #close()}), so implementations need no locking of their own.
 * Each write call must be atomic: either every change is stored or none.
 */
public interface DataStore {

    void open() throws Exception;

    PlayerData.Record loadPlayer(UUID uuid) throws Exception;

    /** Every stored player (used by the offline top and admin lookups by name). */
    List<PlayerData.Record> loadAllPlayers() throws Exception;

    void savePlayers(Collection<PlayerData.Record> records) throws Exception;

    List<GenRecord> loadGenerators() throws Exception;

    /** Upserts {@code changed} and deletes the ids in {@code removed}, in one atomic write. */
    void saveGenerators(Collection<GenRecord> changed, Collection<String> removed) throws Exception;

    /** Small key/value state (active event...). */
    Map<String, String> loadState() throws Exception;

    void saveState(Map<String, String> state) throws Exception;

    void close();

    String name();
}
