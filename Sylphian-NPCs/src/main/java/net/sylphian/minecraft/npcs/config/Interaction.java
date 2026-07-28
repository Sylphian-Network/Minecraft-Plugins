package net.sylphian.minecraft.npcs.config;

import java.util.List;

/** What an NPC does when right-clicked: open a dialogue or run a fixed list of actions. */
public sealed interface Interaction permits Interaction.Dialogue, Interaction.Actions {

    /** Opens the dialogue with the given id. */
    record Dialogue(String dialogueId) implements Interaction {}

    /** Runs each action in order. */
    record Actions(List<NpcAction> actions) implements Interaction {}
}
