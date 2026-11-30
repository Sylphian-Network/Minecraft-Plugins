package net.sylphian.minecraft.quests.event;

import net.sylphian.minecraft.quests.config.QuestDefinition;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;

/**
 * Fired on the main thread at the end of a successful turn-in for read-only observation
 * (a scoreboard line, a clan hook, an announcement). Not cancellable; handlers must not mutate
 * the completion outcome. Fires once the completion is durably recorded, regardless of whether
 * the player is still online to receive the reward summary.
 */
public class QuestCompletedEvent extends Event {

    private static final HandlerList HANDLERS = new HandlerList();

    private final Player player;
    private final QuestDefinition quest;
    private final int timesCompleted;

    public QuestCompletedEvent(Player player, QuestDefinition quest, int timesCompleted) {
        this.player = player;
        this.quest = quest;
        this.timesCompleted = timesCompleted;
    }

    /** @return the completing player */
    public Player player() {
        return player;
    }

    /** @return the completed quest */
    public QuestDefinition quest() {
        return quest;
    }

    /** @return how many times this player has now completed the quest, including this one */
    public int timesCompleted() {
        return timesCompleted;
    }

    @Override
    public HandlerList getHandlers() {
        return HANDLERS;
    }

    public static HandlerList getHandlerList() {
        return HANDLERS;
    }
}
