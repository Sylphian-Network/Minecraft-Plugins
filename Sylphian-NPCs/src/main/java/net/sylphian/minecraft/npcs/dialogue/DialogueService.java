package net.sylphian.minecraft.npcs.dialogue;

import io.papermc.paper.dialog.Dialog;
import io.papermc.paper.registry.data.dialog.ActionButton;
import io.papermc.paper.registry.data.dialog.DialogBase;
import io.papermc.paper.registry.data.dialog.action.DialogAction;
import io.papermc.paper.registry.data.dialog.body.DialogBody;
import io.papermc.paper.registry.data.dialog.type.DialogType;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickCallback;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.sylphian.minecraft.npcs.config.DialogueChoice;
import net.sylphian.minecraft.npcs.config.DialogueDefinition;
import net.sylphian.minecraft.npcs.config.DialogueItemBody;
import net.sylphian.minecraft.npcs.config.DialogueNode;
import net.sylphian.minecraft.npcs.config.NpcAction;
import net.sylphian.minecraft.npcs.placeholder.PlaceholderResolver;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Renders dialogues as native Paper dialog screens with action buttons. Each
 * button runs its choice's action through a server-side click callback, so no
 * chat, session token, or backing command is involved.
 */
public final class DialogueService {

    private static final Component DEFAULT_TITLE = Component.text("Dialogue");
    private static final MiniMessage MINI = MiniMessage.miniMessage();

    private final Plugin plugin;
    private final @Nullable PlaceholderResolver resolver;
    private final DialogueExtensions extensions;
    private final Set<UUID> openViewers = ConcurrentHashMap.newKeySet();

    private final Set<String> warnedText = ConcurrentHashMap.newKeySet();

    private volatile Map<String, DialogueDefinition> dialogues;
    private volatile boolean debug;

    /**
     * @param plugin     the owning plugin
     * @param dialogues  dialogues keyed by id
     * @param extensions the registry of module-provided conditions and actions
     * @param resolver   the PlaceholderAPI bridge, or null when PlaceholderAPI is absent
     */
    public DialogueService(Plugin plugin, Map<String, DialogueDefinition> dialogues,
                           DialogueExtensions extensions, @Nullable PlaceholderResolver resolver) {
        this.plugin = plugin;
        this.dialogues = dialogues;
        this.extensions = extensions;
        this.resolver = resolver;
    }

    /**
     * Resolves placeholders then deserializes MiniMessage. A rejected tag is logged once and shown
     * as plain text rather than thrown.
     */
    private Component render(Player player, String raw) {
        String resolved = resolver != null ? resolver.resolve(player, raw) : raw;
        try {
            return MINI.deserialize(resolved);
        } catch (RuntimeException e) {
            if (warnedText.add(raw)) {
                plugin.getLogger().warning("Dialogue text is not valid MiniMessage: '" + raw
                        + "' (" + e.getMessage() + "); showing it as plain text.");
            }
            return Component.text(resolved);
        }
    }

    public void setDebug(boolean debug) {
        this.debug = debug;
    }

    /** Swaps in reloaded dialogues and clears the parse-warning memory so edits re-warn. */
    public void updateDialogues(Map<String, DialogueDefinition> updated) {
        this.dialogues = updated;
        warnedText.clear();
    }

    /** Opens a dialogue at its entry node, or logs if the id is unknown. */
    public void open(Player player, String dialogueId) {
        DialogueDefinition dialogue = dialogues.get(dialogueId);
        if (dialogue == null) {
            plugin.getLogger().warning("NPC referenced unknown dialogue '" + dialogueId + "'.");
            return;
        }
        if (debug) {
            plugin.getLogger().info("[debug] opening dialogue '" + dialogueId + "' for " + player.getName());
        }
        render(player, dialogue, dialogue.entryNodeId());
    }

    private void render(Player player, DialogueDefinition dialogue, String nodeId) {
        DialogueNode node = dialogue.nodes().get(nodeId);
        if (node == null) {
            plugin.getLogger().warning("Dialogue '" + dialogue.id() + "' has no node '" + nodeId + "'.");
            return;
        }

        List<DialogBody> body = new ArrayList<>();
        for (String line : node.lines()) {
            Component rendered = render(player, line);
            body.add(node.textWidth() > 0 ? DialogBody.plainMessage(rendered, node.textWidth()) : DialogBody.plainMessage(rendered));
        }
        for (DialogueItemBody item : node.items()) {
            body.add(itemBody(player, item));
        }

        List<ActionButton> buttons = new ArrayList<>();
        for (DialogueChoice choice : node.choices()) {
            if (!extensions.visible(player, choice.showIf())) continue;
            buttons.add(button(player, dialogue, nodeId, choice.label(), choice.tooltip(), choice.width(), choice.action()));
        }
        if (buttons.isEmpty()) {
            buttons.add(button(player, dialogue, nodeId, "Close", null, 0, new NpcAction.Close()));
        }

        int columns = node.columns() > 0 ? node.columns() : (dialogue.columns() > 0 ? dialogue.columns() : 1);
        var typeBuilder = DialogType.multiAction(buttons).columns(columns);
        if (dialogue.exitLabel() != null) {
            typeBuilder.exitAction(button(player, dialogue, nodeId, dialogue.exitLabel(), null, 0, new NpcAction.Close()));
        }
        DialogType type = typeBuilder.build();

        Component title = dialogue.title() != null ? render(player, dialogue.title()) : DEFAULT_TITLE;
        Dialog dialog = Dialog.create(factory -> factory.empty()
                .base(DialogBase.builder(title)
                        .canCloseWithEscape(dialogue.closeWithEscape())
                        .pause(false)
                        .afterAction(DialogBase.DialogAfterAction.NONE)
                        .body(body)
                        .build())
                .type(type));

        openViewers.add(player.getUniqueId());
        player.showDialog(dialog);
    }

    /** Closes any dialogue this service opened for the player and drops their tracked state. */
    public void forget(UUID playerId) {
        if (!openViewers.remove(playerId)) return;
        Player player = Bukkit.getPlayer(playerId);
        if (player != null) {
            player.closeDialog();
        }
    }

    /** Closes every dialogue this service has open, e.g. before a reload or on plugin disable. */
    public void closeAll() {
        for (UUID playerId : Set.copyOf(openViewers)) {
            forget(playerId);
        }
    }

    private DialogBody itemBody(Player player, DialogueItemBody item) {
        var builder = DialogBody.item(new ItemStack(item.material()))
                .showTooltip(item.showTooltip())
                .showDecorations(item.showDecorations());
        if (item.text() != null) {
            builder.description(DialogBody.plainMessage(render(player, item.text())));
        }
        if (item.width() > 0) {
            builder.width(item.width());
        }
        if (item.height() > 0) {
            builder.height(item.height());
        }
        return builder.build();
    }

    private ActionButton button(Player player, DialogueDefinition dialogue, String nodeId,
                                String label, @Nullable String tooltip,
                                int width, NpcAction action) {
        ClickCallback.Options options = ClickCallback.Options.builder()
                .uses(ClickCallback.UNLIMITED_USES)
                .build();
        ActionButton.Builder builder = ActionButton.builder(sanitize(render(player, label)))
                .action(DialogAction.customClick(
                        (view, audience) -> Bukkit.getScheduler().runTask(plugin, () -> run(player, dialogue, nodeId, action)),
                        options));
        if (tooltip != null) {
            builder.tooltip(sanitize(render(player, tooltip)));
        }
        if (width > 0) {
            builder.width(width);
        }
        return builder.build();
    }

    private void run(Player player, DialogueDefinition dialogue, String nodeId, NpcAction action) {
        switch (action) {
            case NpcAction.Close ignored -> {
                openViewers.remove(player.getUniqueId());
                player.closeDialog();
            }
            case NpcAction.RunCommand command -> {
                openViewers.remove(player.getUniqueId());
                player.closeDialog();
                player.performCommand(command.command());
            }
            case NpcAction.GotoNode goingTo -> render(player, dialogue, goingTo.nodeId());
            case NpcAction.OpenDialogue opening -> open(player, opening.dialogueId());
            case NpcAction.Custom custom -> {
                extensions.run(player, custom.verb(), custom.arg());
                render(player, dialogue, nodeId);
            }
        }
    }

    /** Removes any click/hover/insertion from a config-authored label, keeping colours. */
    private static Component sanitize(Component component) {
        Component stripped = component.clickEvent(null).hoverEvent(null).insertion(null);
        return stripped.children(stripped.children().stream().map(DialogueService::sanitize).toList());
    }
}
