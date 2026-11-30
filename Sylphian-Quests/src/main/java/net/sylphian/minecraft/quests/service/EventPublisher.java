package net.sylphian.minecraft.quests.service;

import org.bukkit.event.Event;

/** Publishes a Bukkit event. */
@FunctionalInterface
public interface EventPublisher {

    /** Dispatches the event to every registered handler. */
    void publish(Event event);
}
