package net.sylphian.minecraft.quests.dialogue;

import io.papermc.paper.dialog.Dialog;
import io.papermc.paper.registry.data.dialog.ActionButton;
import io.papermc.paper.registry.data.dialog.DialogBase;
import io.papermc.paper.registry.data.dialog.action.DialogAction;
import io.papermc.paper.registry.data.dialog.body.DialogBody;
import io.papermc.paper.registry.data.dialog.type.DialogType;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickCallback;
import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

import java.time.Duration;
import java.util.List;

/** Small helpers for building native Paper dialog screens with server-side button callbacks. */
public final class Dialogs {

    private static final Duration BUTTON_LIFETIME = Duration.ofMinutes(10);

    private Dialogs() {}

    /**
     * Builds a single-column multi-action dialog styled per the given {@link DialogStyle}.
     *
     * @param style   the shared dialog styling
     * @param title   the screen title
     * @param body    the body lines
     * @param buttons the action buttons (must be non-empty)
     * @return the dialog, ready for {@code player.showDialog(...)}
     */
    public static Dialog menu(DialogStyle style, Component title, List<Component> body, List<ActionButton> buttons) {
        List<DialogBody> lines = body.stream().map(line -> (DialogBody) DialogBody.plainMessage(line)).toList();
        return Dialog.create(factory -> factory.empty()
                .base(DialogBase.builder(title)
                        .canCloseWithEscape(style.closeWithEscape())
                        .pause(false)
                        .afterAction(DialogBase.DialogAfterAction.NONE)
                        .body(lines)
                        .build())
                .type(DialogType.multiAction(buttons).columns(Math.max(1, style.columns())).build()));
    }

    /**
     * Builds a button whose click runs {@code action} on the main thread.
     *
     * @param plugin the owning plugin, for scheduling
     * @param width  button width in pixels, or 0 for the engine default
     * @param label  the button label
     * @param action the action to run when clicked
     * @return the action button
     */
    public static ActionButton button(Plugin plugin, int width, Component label, Runnable action) {
        ClickCallback.Options options = ClickCallback.Options.builder()
                .uses(ClickCallback.UNLIMITED_USES)
                .lifetime(BUTTON_LIFETIME)
                .build();
        ActionButton.Builder builder = ActionButton.builder(label)
                .action(DialogAction.customClick(
                        (view, audience) -> Bukkit.getScheduler().runTask(plugin, action),
                        options));
        if (width > 0) {
            builder.width(width);
        }
        return builder.build();
    }
}
