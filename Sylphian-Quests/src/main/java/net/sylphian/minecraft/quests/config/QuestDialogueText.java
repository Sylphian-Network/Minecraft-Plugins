package net.sylphian.minecraft.quests.config;

import net.kyori.adventure.text.Component;

import java.util.List;

/**
 * The lines shown in each state of a quest conversation.
 *
 * @param offer    lines shown when the quest is available to accept
 * @param progress lines shown while the quest is active but not yet complete
 * @param turnIn   lines shown when every objective is met and the quest can be handed in
 */
public record QuestDialogueText(List<Component> offer, List<Component> progress, List<Component> turnIn) {}
