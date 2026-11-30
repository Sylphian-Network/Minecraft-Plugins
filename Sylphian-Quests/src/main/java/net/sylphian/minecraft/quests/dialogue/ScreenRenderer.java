package net.sylphian.minecraft.quests.dialogue;

import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;

import java.util.List;

/** Presents a quest screen to a player. Carries no Paper dialog types. */
@FunctionalInterface
public interface ScreenRenderer {

    /**
     * Shows a screen.
     *
     * @param player  the viewer
     * @param style   the shared dialog styling
     * @param title   the screen title
     * @param body    the body lines
     * @param buttons the buttons, in display order
     */
    void show(Player player, DialogStyle style, Component title, List<Component> body, List<ScreenButton> buttons);
}
