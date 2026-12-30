package dev.privalo.gens.hook;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Array;
import java.lang.reflect.Method;
import java.util.logging.Logger;

/**
 * Optional WorldGuard build check through reflection (no compile-time dependency):
 * RegionQuery#testBuild(adapt(location), WorldGuardPlugin#wrapPlayer(player)), honouring the
 * region bypass permission of WorldGuard itself.
 */
public final class WorldGuardHook {

    private Object query;
    private Object worldGuardPlugin;
    private Object sessionManager;
    private Method adapt;
    private Method adaptWorld;
    private Method wrapPlayer;
    private Method testBuild;
    private Method hasBypass;
    private Object emptyFlags;

    public boolean setup(Logger logger) {
        query = null;
        Plugin worldGuard = Bukkit.getPluginManager().getPlugin("WorldGuard");
        if (worldGuard == null || !worldGuard.isEnabled()) {
            return false;
        }
        try {
            ClassLoader loader = worldGuard.getClass().getClassLoader();
            Class<?> wgClass = Class.forName("com.sk89q.worldguard.WorldGuard", true, loader);
            Class<?> platformClass = Class.forName("com.sk89q.worldguard.internal.platform.WorldGuardPlatform", true, loader);
            Class<?> containerClass = Class.forName("com.sk89q.worldguard.protection.regions.RegionContainer", true, loader);
            Class<?> queryClass = Class.forName("com.sk89q.worldguard.protection.regions.RegionQuery", true, loader);
            Class<?> weLocation = Class.forName("com.sk89q.worldedit.util.Location", true, loader);
            Class<?> weWorld = Class.forName("com.sk89q.worldedit.world.World", true, loader);
            Class<?> adapter = Class.forName("com.sk89q.worldedit.bukkit.BukkitAdapter", true, loader);
            Class<?> localPlayer = Class.forName("com.sk89q.worldguard.LocalPlayer", true, loader);
            Class<?> stateFlag = Class.forName("com.sk89q.worldguard.protection.flags.StateFlag", true, loader);
            Class<?> sessionClass = Class.forName("com.sk89q.worldguard.session.SessionManager", true, loader);

            Object instance = wgClass.getMethod("getInstance").invoke(null);
            Object platform = wgClass.getMethod("getPlatform").invoke(instance);
            Object container = platformClass.getMethod("getRegionContainer").invoke(platform);
            sessionManager = platformClass.getMethod("getSessionManager").invoke(platform);
            hasBypass = sessionClass.getMethod("hasBypass", localPlayer, weWorld);
            adapt = adapter.getMethod("adapt", Location.class);
            adaptWorld = adapter.getMethod("adapt", org.bukkit.World.class);
            worldGuardPlugin = worldGuard;
            wrapPlayer = worldGuard.getClass().getMethod("wrapPlayer", Player.class);
            emptyFlags = Array.newInstance(stateFlag, 0);
            testBuild = queryClass.getMethod("testBuild", weLocation, localPlayer, emptyFlags.getClass());
            query = containerClass.getMethod("createQuery").invoke(container);
            logger.info("WorldGuard detectado: se respetan sus regiones al colocar generadores y cosechar en área.");
            return true;
        } catch (ReflectiveOperationException | LinkageError | RuntimeException ex) {
            logger.warning("No se pudo enlazar con WorldGuard (" + ex.getClass().getSimpleName() + "); se omite su protección.");
            query = null;
            return false;
        }
    }

    public boolean available() {
        return query != null;
    }

    /** True when WorldGuard lets the player build there (true when WorldGuard is not present). */
    public boolean canBuild(Player player, Location location) {
        if (query == null || location.getWorld() == null) {
            return true;
        }
        try {
            Object wrapped = wrapPlayer.invoke(worldGuardPlugin, player);
            Object bypass = hasBypass.invoke(sessionManager, wrapped, adaptWorld.invoke(null, location.getWorld()));
            if (bypass instanceof Boolean b && b) {
                return true;
            }
            Object allowed = testBuild.invoke(query, adapt.invoke(null, location), wrapped, emptyFlags);
            return !(allowed instanceof Boolean b) || b;
        } catch (ReflectiveOperationException | RuntimeException ex) {
            return true;
        }
    }
}
