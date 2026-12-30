package dev.privalo.gens.hook;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;
import java.util.logging.Logger;

/**
 * Optional RadiantClaims integration through reflection: a player may build at a location when it is not
 * claimed or when their role in the claim is at least MEMBER (RadiantClaims bypass mode counts as OWNER).
 */
public final class ClaimsHook {

    private Object manager;
    private Method at;
    private Method role;
    private Method atLeast;
    private Object member;

    public boolean setup(Logger logger) {
        manager = null;
        Plugin claims = Bukkit.getPluginManager().getPlugin("RadiantClaims");
        if (claims == null || !claims.isEnabled()) {
            return false;
        }
        try {
            ClassLoader loader = claims.getClass().getClassLoader();
            Class<?> managerClass = Class.forName("dev.privalo.claims.claim.ClaimManager", true, loader);
            Class<?> claimClass = Class.forName("dev.privalo.claims.claim.Claim", true, loader);
            Class<?> roleClass = Class.forName("dev.privalo.claims.claim.ClaimRole", true, loader);
            Object instance = claims.getClass().getMethod("claims").invoke(claims);
            at = managerClass.getMethod("at", Location.class);
            role = managerClass.getMethod("role", Player.class, claimClass);
            atLeast = roleClass.getMethod("atLeast", roleClass);
            member = roleClass.getMethod("valueOf", String.class).invoke(null, "MEMBER");
            manager = instance;
            logger.info("RadiantClaims detectado: se respetan sus parcelas al colocar generadores y cosechar en área.");
            return true;
        } catch (ReflectiveOperationException | LinkageError | RuntimeException ex) {
            logger.warning("No se pudo enlazar con RadiantClaims (" + ex.getClass().getSimpleName() + "); se omite su protección.");
            manager = null;
            return false;
        }
    }

    public boolean available() {
        return manager != null;
    }

    /** True when the location is unclaimed or the player is at least a member of the claim. */
    public boolean canBuild(Player player, Location location) {
        if (manager == null) {
            return true;
        }
        try {
            Object claim = at.invoke(manager, location);
            if (claim == null) {
                return true;
            }
            Object playerRole = role.invoke(manager, player, claim);
            Object allowed = atLeast.invoke(playerRole, member);
            return allowed instanceof Boolean b && b;
        } catch (ReflectiveOperationException | RuntimeException ex) {
            return true;
        }
    }
}
