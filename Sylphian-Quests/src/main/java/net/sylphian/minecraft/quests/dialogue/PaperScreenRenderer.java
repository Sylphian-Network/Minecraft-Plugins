package net.sylphian.minecraft.quests.dialogue;

import io.papermc.paper.registry.data.dialog.ActionButton;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.util.List;

/** Renders quest screens as native Paper dialogs. */
public final class PaperScreenRenderer implements ScreenRenderer {

    private final Plugin plugin;

    public PaperScreenRenderer(Plugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public void show(Player player, DialogStyle style, Component title,
                     List<Component> body, List<ScreenButton> buttons) {
        List<ActionButton> actions = buttons.stream()
                .map(button -> Dialogs.button(plugin, style.buttonWidth(), button.label(), button.action()))
                .toList();
        player.showDialog(Dialogs.menu(style, title, body, actions));
    }
}
