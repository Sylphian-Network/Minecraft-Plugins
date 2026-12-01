package net.sylphian.minecraft.fishing.event;

import net.sylphian.minecraft.fishing.fish.Rarity;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import org.jspecify.annotations.Nullable;

/**
 * Fired on the main thread at the end of a successful catch for read-only observation
 * (stats, quest progress). Not cancellable; handlers must not mutate the catch outcome.
 * The {@code fishId} is the loot-table entry id and is present for every catch, standard
 * or external; {@code externalItemId} is the {@code namespace:id} for external-item catches
 * and null for standard fish.
 */
public class FishCaughtEvent extends Event {

    private static final HandlerList HANDLERS = new HandlerList();

    private final Player player;
    private final String fishId;
    private final @Nullable String externalItemId;
    private final Rarity rarity;

    public FishCaughtEvent(Player player, String fishId, @Nullable String externalItemId, Rarity rarity) {
        this.player = player;
        this.fishId = fishId;
        this.externalItemId = externalItemId;
        this.rarity = rarity;
    }

    /** @return the catching player */
    public Player player() {
        return player;
    }

    /** @return the loot-table entry id of the catch */
    public String fishId() {
        return fishId;
    }

    /** @return the external {@code namespace:id} for an external-item catch, or null for a standard fish */
    public @Nullable String externalItemId() {
        return externalItemId;
    }

    /** @return the rarity of the catch */
    public Rarity rarity() {
        return rarity;
    }

    @Override
    public HandlerList getHandlers() {
        return HANDLERS;
    }

    public static HandlerList getHandlerList() {
        return HANDLERS;
    }
}
