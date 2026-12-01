package net.sylphian.minecraft.quests.event;

import net.sylphian.minecraft.quests.config.QuestDefinition;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;

/**
 * Fired on the main thread at the end of a successful acceptance for read-only observation
 * (a scoreboard line, a clan hook, an announcement). Not cancellable; handlers must not mutate
 * the acceptance outcome.
 */
public class QuestAcceptedEvent extends Event {

    private static final HandlerList HANDLERS = new HandlerList();

    private final Player player;
    private final QuestDefinition quest;

    public QuestAcceptedEvent(Player player, QuestDefinition quest) {
        this.player = player;
        this.quest = quest;
    }

    /** @return the accepting player */
    public Player player() {
        return player;
    }

    /** @return the accepted quest */
    public QuestDefinition quest() {
        return quest;
    }

    @Override
    public HandlerList getHandlers() {
        return HANDLERS;
    }

    public static HandlerList getHandlerList() {
        return HANDLERS;
    }
}
