package net.sylphian.minecraft.quests.dialogue;

import net.kyori.adventure.text.Component;

/**
 * One button on a quest screen.
 *
 * @param label  the button label
 * @param action the action to run on the main thread when clicked
 */
public record ScreenButton(Component label, Runnable action) {
}
