package net.sylphian.minecraft.npcs.api;

import java.util.Collection;
import java.util.Optional;

/**
 * The public, cross-plugin contract for Sylphian-NPCs, obtained via {@link NpcProvider}.
 * Lets other modules attach behaviour to NPC interactions and resolve interacted entities.
 */
public interface NpcAPI {

    /**
     * Registers a handler invoked when the given NPC is right-clicked, before its
     * config actions. A later registration for the same id replaces the earlier one.
     *
     * @param npcId   the NPC id to handle
     * @param handler the interaction handler
     */
    void registerHandler(String npcId, NpcInteractionHandler handler);

    /**
     * Removes any handler registered for the given NPC id.
     *
     * @param npcId the NPC id
     */
    void unregisterHandler(String npcId);

    /** @return every defined NPC id */
    Collection<String> definedNpcIds();

    /**
     * Registers a resolver for dialogue {@code show-if} conditions of the given prefix,
     * replacing any earlier one for that prefix.
     *
     * @param prefix   the condition prefix, e.g. {@code flag} for {@code show-if: "flag:met_guide"}
     * @param resolver decides visibility
     */
    void registerDialogueCondition(String prefix, DialogueConditionResolver resolver);

    /**
     * Removes any resolver registered for the given condition prefix.
     *
     * @param prefix the condition prefix
     */
    void unregisterDialogueCondition(String prefix);

    /**
     * Registers a handler for dialogue actions of the form {@code custom: <verb> <arg>},
     * replacing any earlier one for that verb.
     *
     * @param verb    the action verb, e.g. {@code set-flag}
     * @param handler runs the action on the main thread
     */
    void registerDialogueAction(String verb, DialogueActionHandler handler);

    /**
     * Removes any handler registered for the given action verb.
     *
     * @param verb the action verb
     */
    void unregisterDialogueAction(String verb);

    /**
     * Resolves a client-side entity id (e.g. from an interact packet) to its NPC id.
     *
     * @param entityId the client entity id
     * @return the NPC id, or empty if no NPC uses that entity id
     */
    Optional<String> npcAt(int entityId);
}
