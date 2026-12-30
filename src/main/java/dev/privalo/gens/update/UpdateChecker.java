package dev.privalo.gens.update;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.privalo.gens.RadiantGens;
import org.bukkit.Bukkit;
import org.bukkit.configuration.Configuration;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Asynchronous update checker (GitHub Releases or SpigotMC through Spiget) with a 5 s timeout.
 * Every key falls back to the value shipped in the jar when it is missing or malformed after a reload,
 * a previous "update available" notice is cleared at the start of each check, and network errors or
 * 404 answers (no release published yet) are ignored silently.
 */
public final class UpdateChecker implements Listener {

    private static final Duration TIMEOUT = Duration.ofSeconds(5);
    private static final Pattern REPO = Pattern.compile("[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+");
    private static final Pattern AUTHOR = Pattern.compile("authors/(?:[^/]*\\.)?(\\d+)/?");

    /** What the last successful check found. */
    public record Result(String installed, String latest, String url, String source) {
    }

    private final RadiantGens plugin;
    private final AtomicInteger generation = new AtomicInteger();
    private volatile Result available;

    public UpdateChecker(RadiantGens plugin) {
        this.plugin = plugin;
    }

    /** Update found by the last check, or null when up to date / unknown. */
    public Result available() {
        return available;
    }

    /** Starts a new asynchronous check (called on enable and on reload). */
    public void check() {
        int run = generation.incrementAndGet();
        available = null;
        if (!bool("update-checker.enabled")) {
            return;
        }
        String source = string("update-checker.source").toLowerCase(Locale.ROOT);
        if (!source.equals("github") && !source.equals("spigot")) {
            plugin.getLogger().fine("update-checker.source inválido ('" + source + "'); se usa el valor del jar.");
            source = defaults().getString("update-checker.source", "github").toLowerCase(Locale.ROOT);
        }
        String installed = plugin.getPluginMeta().getVersion();
        String userAgent = "RadiantGens/" + installed + " (update-checker)";
        HttpClient client = HttpClient.newBuilder()
                .connectTimeout(TIMEOUT)
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();

        CompletableFuture<Result> future = source.equals("spigot")
                ? spigot(client, userAgent, installed)
                : github(client, userAgent, installed);
        if (future == null) {
            return;
        }
        future.whenComplete((result, error) -> {
            if (run != generation.get()) {
                return;
            }
            if (error != null || result == null) {
                plugin.getLogger().fine("update-checker: no se pudo comprobar ("
                        + (error == null ? "respuesta sin versión" : rootMessage(error)) + ").");
                return;
            }
            if (!Versions.isNewer(result.latest(), installed)) {
                plugin.getLogger().fine("update-checker: RadiantGens " + installed + " está al día (última: " + result.latest() + ").");
                return;
            }
            available = result;
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (run == generation.get()) {
                    announce(result);
                }
            });
        });
    }

    private CompletableFuture<Result> github(HttpClient client, String userAgent, String installed) {
        String repo = string("update-checker.github-repo");
        if (!REPO.matcher(repo).matches()) {
            repo = defaults().getString("update-checker.github-repo", "");
            if (!REPO.matcher(repo).matches()) {
                return null;
            }
        }
        URI api = URI.create("https://api.github.com/repos/" + repo + "/releases/latest");
        String fallback = "https://github.com/" + repo + "/releases/latest";
        return fetch(client, api, userAgent, "application/vnd.github+json").thenApply(json -> {
            String tag = text(json, "tag_name");
            String url = text(json, "html_url");
            return tag == null ? null : new Result(installed, Versions.normalize(tag), url == null ? fallback : url, "GitHub");
        });
    }

    private CompletableFuture<Result> spigot(HttpClient client, String userAgent, String installed) {
        int id = plugin.getConfig().isInt("update-checker.spigot-resource-id")
                ? plugin.getConfig().getInt("update-checker.spigot-resource-id")
                : defaults().getInt("update-checker.spigot-resource-id", 0);
        CompletableFuture<Integer> resourceId;
        if (id > 0) {
            resourceId = CompletableFuture.completedFuture(id);
        } else {
            int author = authorId(string("update-checker.spigot-author-url"));
            if (author <= 0) {
                author = authorId(defaults().getString("update-checker.spigot-author-url", ""));
            }
            if (author <= 0) {
                return null;
            }
            URI list = URI.create("https://api.spiget.org/v2/authors/" + author + "/resources?size=100&fields=id,name");
            resourceId = fetch(client, list, userAgent, "application/json").thenApply(UpdateChecker::findOwnResource);
        }
        return resourceId.thenCompose(resource -> {
            if (resource == null || resource <= 0) {
                return CompletableFuture.completedFuture(null);
            }
            URI api = URI.create("https://api.spiget.org/v2/resources/" + resource + "/versions/latest");
            String download = "https://www.spigotmc.org/resources/" + resource + "/";
            return fetch(client, api, userAgent, "application/json").thenApply(json -> {
                String name = text(json, "name");
                return name == null ? null : new Result(installed, Versions.normalize(name), download, "SpigotMC");
            });
        });
    }

    /** Value of the live config, or the jar default when missing / blank. */
    private String string(String path) {
        String value = plugin.getConfig().getString(path);
        if (value == null || value.isBlank()) {
            value = defaults().getString(path, "");
        }
        return value.trim();
    }

    private boolean bool(String path) {
        FileConfiguration config = plugin.getConfig();
        return config.isBoolean(path) ? config.getBoolean(path) : defaults().getBoolean(path, true);
    }

    private Configuration defaults() {
        Configuration defaults = plugin.getConfig().getDefaults();
        return defaults == null ? plugin.getConfig() : defaults;
    }

    /** GET with timeout + User-Agent; completes exceptionally for any non-200 answer (404 = no releases yet). */
    private static CompletableFuture<JsonElement> fetch(HttpClient client, URI uri, String userAgent, String accept) {
        HttpRequest request = HttpRequest.newBuilder(uri)
                .timeout(TIMEOUT)
                .header("User-Agent", userAgent)
                .header("Accept", accept)
                .GET()
                .build();
        return client.sendAsync(request, HttpResponse.BodyHandlers.ofString())
                .orTimeout(TIMEOUT.toSeconds() * 2, TimeUnit.SECONDS)
                .thenApply(response -> {
                    if (response.statusCode() != 200) {
                        throw new IllegalStateException("HTTP " + response.statusCode());
                    }
                    return JsonParser.parseString(response.body());
                });
    }

    /** "https://www.spigotmc.org/resources/authors/name.1619961/" → 1619961 (0 when not found). */
    static int authorId(String url) {
        Matcher matcher = AUTHOR.matcher(url == null ? "" : url);
        if (!matcher.find()) {
            return 0;
        }
        try {
            return Integer.parseInt(matcher.group(1));
        } catch (NumberFormatException ex) {
            return 0;
        }
    }

    /** Id of the resource named like this plugin in a Spiget resource list, or null. */
    private static Integer findOwnResource(JsonElement json) {
        if (json == null || !json.isJsonArray()) {
            return null;
        }
        for (JsonElement element : json.getAsJsonArray()) {
            String name = text(element, "name");
            String id = text(element, "id");
            if (name != null && id != null && name.toLowerCase(Locale.ROOT).replace(" ", "").contains("radiantgens")) {
                try {
                    return Integer.parseInt(id);
                } catch (NumberFormatException ex) {
                    return null;
                }
            }
        }
        return null;
    }

    private static String text(JsonElement json, String key) {
        if (json == null || !json.isJsonObject()) {
            return null;
        }
        JsonObject object = json.getAsJsonObject();
        JsonElement value = object.get(key);
        if (value == null || value.isJsonNull() || !value.isJsonPrimitive()) {
            return null;
        }
        String result = value.getAsString().trim();
        return result.isEmpty() ? null : result;
    }

    private static String rootMessage(Throwable error) {
        Throwable root = error;
        while (root.getCause() != null && root.getCause() != root) {
            root = root.getCause();
        }
        String message = root.getMessage();
        return root.getClass().getSimpleName() + (message == null ? "" : ": " + message);
    }

    private void announce(Result result) {
        if (!plugin.isEnabled()) {
            return;
        }
        plugin.getLogger().warning("============================================================");
        plugin.getLogger().warning(" ¡Hay una nueva versión de RadiantGens disponible! (" + result.source() + ")");
        plugin.getLogger().warning("   Versión instalada : " + result.installed());
        plugin.getLogger().warning("   Nueva versión     : " + result.latest());
        plugin.getLogger().warning("   Descarga          : " + result.url());
        plugin.getLogger().warning("============================================================");
        if (bool("update-checker.notify-admins-on-join")) {
            for (Player player : Bukkit.getOnlinePlayers()) {
                notify(player, result);
            }
        }
    }

    private void notify(Player player, Result result) {
        if (!player.hasPermission("radiantgens.admin")) {
            return;
        }
        plugin.msg().send(player, "update-available", "installed", result.installed(), "latest", result.latest(),
                "url", result.url(), "source", result.source());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) {
        Result result = available;
        if (result == null || !bool("update-checker.enabled") || !bool("update-checker.notify-admins-on-join")) {
            return;
        }
        Player player = event.getPlayer();
        if (!player.hasPermission("radiantgens.admin")) {
            return;
        }
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (player.isOnline() && available == result) {
                notify(player, result);
            }
        }, 60L);
    }
}
