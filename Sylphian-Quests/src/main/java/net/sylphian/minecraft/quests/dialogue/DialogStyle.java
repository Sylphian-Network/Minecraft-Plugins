package net.sylphian.minecraft.quests.dialogue;

/**
 * Shared styling for the quest dialog screens.
 *
 * @param columns        button grid columns
 * @param buttonWidth    button width in pixels, or 0 for the engine default
 * @param closeWithEscape whether the player may close a screen with ESC
 */
public record DialogStyle(int columns, int buttonWidth, boolean closeWithEscape) {

    /** The default look: a single column, engine-default button width, ESC-closable. */
    public static final DialogStyle DEFAULT = new DialogStyle(1, 0, true);
}
