package net.sylphian.minecraft.quests.support;

import net.sylphian.minecraft.quests.service.EventPublisher;
import org.bukkit.event.Event;

import java.util.ArrayList;
import java.util.List;

/** Captures published events instead of dispatching them through a live plugin manager. */
public final class RecordingEvents implements EventPublisher {

    private final List<Event> published = new ArrayList<>();

    @Override
    public void publish(Event event) {
        published.add(event);
    }

    /** @return every event published, in publish order */
    public List<Event> published() {
        return List.copyOf(published);
    }

    /** @return the published events assignable to {@code type}, in publish order */
    public <T extends Event> List<T> ofType(Class<T> type) {
        return published.stream().filter(type::isInstance).map(type::cast).toList();
    }

    public void clear() {
        published.clear();
    }
}
