package dev.privalo.gens.hook;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;
import java.util.logging.Logger;

/**
 * Optional sell prices from shop plugins (reflection, no compile-time dependency), used for items that
 * have no value in worth.yml: ShopGUIPlus (per-player sell price) and EssentialsX (worth.yml of Essentials).
 * Prices are per single item.
 */
public final class ShopHook {

    private Method shopGuiSell;
    private Object essentials;
    private Object essentialsWorth;
    private Method essentialsPrice;

    public void setup(Logger logger) {
        shopGuiSell = null;
        essentials = null;
        Plugin shopGui = Bukkit.getPluginManager().getPlugin("ShopGUIPlus");
        if (shopGui != null && shopGui.isEnabled()) {
            try {
                Class<?> api = Class.forName("net.brcdev.shopgui.ShopGuiPlusApi", true, shopGui.getClass().getClassLoader());
                shopGuiSell = api.getMethod("getItemStackPriceSell", Player.class, ItemStack.class);
                logger.info("ShopGUIPlus detectado: se usa como tabla de precios de respaldo.");
            } catch (ReflectiveOperationException | LinkageError ex) {
                logger.warning("No se pudo enlazar con ShopGUIPlus (" + ex.getClass().getSimpleName() + ").");
            }
        }
        Plugin ess = Bukkit.getPluginManager().getPlugin("Essentials");
        if (ess != null && ess.isEnabled()) {
            try {
                ClassLoader loader = ess.getClass().getClassLoader();
                Class<?> iEssentials = Class.forName("com.earth2me.essentials.IEssentials", true, loader);
                Object worth = ess.getClass().getMethod("getWorth").invoke(ess);
                essentialsPrice = worth.getClass().getMethod("getPrice", iEssentials, ItemStack.class);
                essentialsWorth = worth;
                essentials = ess;
                logger.info("EssentialsX detectado: su worth.yml se usa como tabla de precios de respaldo.");
            } catch (ReflectiveOperationException | LinkageError | RuntimeException ex) {
                logger.warning("No se pudo enlazar con EssentialsX worth (" + ex.getClass().getSimpleName() + ").");
                essentials = null;
            }
        }
    }

    public boolean available() {
        return shopGuiSell != null || essentials != null;
    }

    /** Sell price of one item of this stack, or 0 when no shop knows it. */
    public double price(Player player, ItemStack item) {
        ItemStack single = item.clone();
        single.setAmount(1);
        if (shopGuiSell != null && player != null) {
            try {
                Object value = shopGuiSell.invoke(null, player, single);
                if (value instanceof Number number && number.doubleValue() > 0) {
                    return number.doubleValue();
                }
            } catch (ReflectiveOperationException | RuntimeException ex) {
                shopGuiSell = null;
            }
        }
        if (essentials != null) {
            try {
                Object value = essentialsPrice.invoke(essentialsWorth, essentials, single);
                if (value instanceof Number number && number.doubleValue() > 0) {
                    return number.doubleValue();
                }
            } catch (ReflectiveOperationException | RuntimeException ex) {
                essentials = null;
            }
        }
        return 0;
    }
}
