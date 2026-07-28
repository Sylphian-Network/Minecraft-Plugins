package net.sylphian.minecraft.npcs.render;

import com.github.retrooper.packetevents.protocol.player.TextureProperty;
import com.google.gson.Gson;
import com.google.gson.JsonSyntaxException;
import net.sylphian.minecraft.npcs.config.SkinSpec;
import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;
import org.jspecify.annotations.Nullable;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.logging.Level;

/**
 * Resolves player-model skins. A direct texture is used immediately; a player
 * name is looked up from Mojang off the main thread and cached by lowercase name.
 * A failed lookup is cached too, so a bad name isn't re-fetched on every reload.
 */
public final class SkinService {

    private static final Gson GSON = new Gson();
    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(5);
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(5);

    private record MojangProfileId(String id, String name) {}

    private record SessionProfile(String id, String name, List<ProfileProperty> properties) {}

    private record ProfileProperty(String name, String value, String signature) {}

    private final Plugin plugin;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(CONNECT_TIMEOUT).build();
    private final ConcurrentHashMap<String, Optional<TextureProperty>> cache = new ConcurrentHashMap<>();

    public SkinService(Plugin plugin) {
        this.plugin = plugin;
    }

    /** Releases the HTTP client's resources; call on plugin disable. */
    public void close() {
        http.close();
    }

    /**
     * Resolves the skin for a spec and invokes {@code onResolved} on the main
     * thread once a texture is available. A direct texture resolves synchronously;
     * a name lookup resolves later. Does nothing if the skin cannot be resolved.
     *
     * @param spec       the skin source, may be null
     * @param onResolved the main-thread callback receiving the resolved texture
     */
    public void resolve(SkinSpec spec, Consumer<TextureProperty> onResolved) {
        if (spec == null) return;

        if (spec.isDirect()) {
            onResolved.accept(new TextureProperty("textures", spec.texture(), spec.signature()));
            return;
        }

        String name = spec.playerName();
        if (name == null || name.isBlank()) return;
        String key = name.toLowerCase(Locale.ROOT);

        Optional<TextureProperty> cached = cache.get(key);
        if (cached != null) {
            cached.ifPresent(onResolved);
            return;
        }

        fetch(name).thenAccept(resolved -> {
            cache.put(key, resolved);
            resolved.ifPresent(texture -> {
                if (!plugin.isEnabled()) return;
                Bukkit.getScheduler().runTask(plugin, () -> onResolved.accept(texture));
            });
        });
    }

    private CompletableFuture<Optional<TextureProperty>> fetch(String name) {
        HttpRequest idRequest = HttpRequest.newBuilder()
                .uri(URI.create("https://api.mojang.com/users/profiles/minecraft/" + name))
                .timeout(REQUEST_TIMEOUT)
                .GET().build();

        return http.sendAsync(idRequest, HttpResponse.BodyHandlers.ofString())
                .thenCompose(idResponse -> {
                    String id = parseId(idResponse);
                    if (idResponse.statusCode() != 200 || id == null) {
                        plugin.getLogger().warning("Could not resolve skin for player '" + name + "'.");
                        return CompletableFuture.completedFuture(Optional.<TextureProperty>empty());
                    }
                    HttpRequest profileRequest = HttpRequest.newBuilder()
                            .uri(URI.create("https://sessionserver.mojang.com/session/minecraft/profile/"
                                    + id + "?unsigned=false"))
                            .timeout(REQUEST_TIMEOUT)
                            .GET().build();
                    return http.sendAsync(profileRequest, HttpResponse.BodyHandlers.ofString())
                            .thenApply(this::parseTexture);
                })
                .exceptionally(error -> {
                    plugin.getLogger().log(Level.WARNING, "Skin lookup failed for '" + name + "'.", error);
                    return Optional.empty();
                });
    }

    private @Nullable String parseId(HttpResponse<String> response) {
        try {
            MojangProfileId profile = GSON.fromJson(response.body(), MojangProfileId.class);
            return profile == null ? null : profile.id();
        } catch (JsonSyntaxException e) {
            return null;
        }
    }

    private Optional<TextureProperty> parseTexture(HttpResponse<String> response) {
        if (response.statusCode() != 200) return Optional.empty();
        try {
            SessionProfile profile = GSON.fromJson(response.body(), SessionProfile.class);
            if (profile == null || profile.properties() == null) return Optional.empty();
            for (ProfileProperty property : profile.properties()) {
                if ("textures".equals(property.name())) {
                    return Optional.of(new TextureProperty("textures", property.value(), property.signature()));
                }
            }
            return Optional.empty();
        } catch (JsonSyntaxException e) {
            return Optional.empty();
        }
    }
}
