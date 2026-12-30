package dev.privalo.gens.data;

import java.util.UUID;

/**
 * Immutable snapshot of one placed generator, as written by the storage thread.
 *
 * @param stored virtual buffer encoded as "dropId=amount;dropId=amount" (empty when nothing is stored)
 * @param level  internal upgrade level inside the tier (0 = none)
 * @param mode   delivery mode name (AUTO, STORAGE, GROUND)
 */
public record GenRecord(String world, int x, int y, int z, UUID owner, String tier, boolean corrupted,
                        long placedAt, String stored, int level, String mode) {

    /** Primary key "world;x;y;z". */
    public String id() {
        return id(world, x, y, z);
    }

    public static String id(String world, int x, int y, int z) {
        return world + ";" + x + ";" + y + ";" + z;
    }
}
