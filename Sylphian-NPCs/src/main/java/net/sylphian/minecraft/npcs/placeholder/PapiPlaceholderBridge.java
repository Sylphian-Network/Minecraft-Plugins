package net.sylphian.minecraft.npcs.placeholder;

import me.clip.placeholderapi.PlaceholderAPI;
import org.bukkit.entity.Player;

/** Delegates to PlaceholderAPI. Only instantiated when PlaceholderAPI is present. */
public final class PapiPlaceholderBridge implements PlaceholderResolver {

    @Override
    public String resolve(Player player, String raw) {
        return PlaceholderAPI.setPlaceholders(player, raw);
    }
}
