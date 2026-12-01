package net.sylphian.minecraft.quests.api;

import net.sylphian.minecraft.quests.objective.CollectObjectiveType;
import net.sylphian.minecraft.quests.objective.KillObjectiveType;
import net.sylphian.minecraft.quests.objective.ReachObjectiveType;
import net.sylphian.minecraft.quests.objective.SkillObjectiveType;
import org.jspecify.annotations.Nullable;

import java.util.Collection;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Central registry of objective kinds. The four built-in kinds are seeded once and are
 * always available, with no live plugin required; content modules register and unregister
 * their own kinds around their lifecycle.
 */
public final class QuestObjectiveRegistry {

    private static final ConcurrentHashMap<String, ObjectiveType> types = new ConcurrentHashMap<>();
    private static volatile @Nullable Runnable changeListener;

    static {
        for (ObjectiveType builtin : new ObjectiveType[]{
                new CollectObjectiveType(), new KillObjectiveType(),
                new ReachObjectiveType(), new SkillObjectiveType()}) {
            types.put(builtin.typeId(), builtin);
        }
    }

    private QuestObjectiveRegistry() {
    }

    /**
     * Sets the callback fired whenever the registered kinds change, so Quests can
     * re-parse config and resolve newly available kinds. Set by Sylphian-Quests onEnable,
     * cleared with null on disable.
     *
     * @param listener the change callback, or null to clear
     */
    public static void setChangeListener(@Nullable Runnable listener) {
        changeListener = listener;
    }

    /**
     * Registers an objective kind, replacing any existing kind with the same type id.
     *
     * @param type the kind to register
     */
    public static void register(ObjectiveType type) {
        types.put(type.typeId(), type);
        fireChanged();
    }

    /**
     * Removes every kind registered under {@code namespace}. Call from the owning
     * content plugin's onDisable. Built-in kinds ({@code "sylphian-quests"}) are never
     * removed.
     *
     * @param namespace the namespace to clear
     */
    public static void unregister(String namespace) {
        if ("sylphian-quests".equals(namespace)) return;
        boolean removed = types.values().removeIf(type -> type.namespace().equals(namespace));
        if (removed) fireChanged();
    }

    /**
     * Returns the kind registered for a YAML {@code type:} token.
     *
     * @param typeId the type token
     * @return the kind, or empty if none is registered
     */
    public static Optional<ObjectiveType> get(String typeId) {
        return Optional.ofNullable(types.get(typeId));
    }

    /** @return every registered type token */
    public static Set<String> typeIds() {
        return Set.copyOf(types.keySet());
    }

    /** @return every registered kind */
    public static Collection<ObjectiveType> all() {
        return Set.copyOf(types.values());
    }

    private static void fireChanged() {
        Runnable listener = changeListener;
        if (listener != null) listener.run();
    }
}
