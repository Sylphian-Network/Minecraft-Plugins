package net.sylphian.minecraft.npcs.service;

import net.sylphian.minecraft.npcs.api.DialogueActionHandler;
import net.sylphian.minecraft.npcs.api.DialogueConditionResolver;
import net.sylphian.minecraft.npcs.api.NpcAPI;
import net.sylphian.minecraft.npcs.api.NpcInteractionHandler;
import net.sylphian.minecraft.npcs.config.Interaction;
import net.sylphian.minecraft.npcs.config.InteractionPolicy;
import net.sylphian.minecraft.npcs.config.NpcAction;
import net.sylphian.minecraft.npcs.config.NpcConfig;
import net.sylphian.minecraft.npcs.config.NpcDefinition;
import net.kyori.adventure.text.Component;
import net.sylphian.minecraft.npcs.dialogue.DialogueExtensions;
import net.sylphian.minecraft.npcs.dialogue.DialogueService;
import net.sylphian.minecraft.npcs.render.NpcEntity;
import net.sylphian.minecraft.npcs.render.NpcRenderer;
import org.bukkit.entity.Player;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Resolves NPC interactions to registered handlers or config actions. */
public final class NpcService implements NpcAPI {

    private record CooldownKey(UUID playerId, String npcId) {}

    private final NpcRenderer renderer;
    private final DialogueService dialogueService;
    private final DialogueExtensions extensions;
    private final ConcurrentHashMap<String, NpcInteractionHandler> handlers = new ConcurrentHashMap<>();
    private final Map<CooldownKey, Long> cooldowns = new ConcurrentHashMap<>();

    private volatile NpcConfig config;

    public NpcService(NpcRenderer renderer, DialogueService dialogueService,
                      DialogueExtensions extensions, NpcConfig config) {
        this.renderer = renderer;
        this.dialogueService = dialogueService;
        this.extensions = extensions;
        this.config = config;
    }

    /** Swaps in reloaded config. */
    public void updateConfig(NpcConfig updated) {
        this.config = updated;
    }

    /**
     * Dispatches a right-click: an NPC on its schedule routine (unavailable) is skipped first,
     * then the registered handler runs, then the {@code interact} interaction, subject to
     * permission and cooldown gating. Must run on the main thread.
     *
     * @param player   the interacting player
     * @param entityId the client entity id that was clicked
     */
    public void dispatch(Player player, int entityId) {
        Optional<NpcEntity> found = renderer.entityAt(entityId);
        if (found.isEmpty()) return;
        NpcEntity entity = found.get();
        if (!entity.isAvailable()) {
            Component busy = entity.busyMessage();
            if (busy != null) player.sendActionBar(busy);
            return;
        }
        String npcId = entity.npcId();

        NpcDefinition definition = config.npcs().get(npcId);
        NpcInteractionHandler handler = handlers.get(npcId);
        Interaction interaction = definition == null ? null : definition.interaction();

        boolean hasAction = handler != null || interaction != null;
        if (hasAction && definition != null && !passesPolicy(player, npcId, definition)) return;

        renderer.swingArm(entityId);

        if (handler != null && handler.handle(player, npcId)) return;
        if (interaction == null) return;

        switch (interaction) {
            case Interaction.Dialogue dialogue -> dialogueService.open(player, dialogue.dialogueId());
            case Interaction.Actions actions -> actions.actions().forEach(action -> runAction(player, action));
        }
    }

    private boolean passesPolicy(Player player, String npcId, NpcDefinition definition) {
        InteractionPolicy policy = definition.policy();
        if (policy.permission() != null && !player.hasPermission(policy.permission())) {
            if (policy.permissionMessage() != null) player.sendActionBar(policy.permissionMessage());
            return false;
        }
        long cooldownMillis = policy.cooldownMillis() >= 0
                ? policy.cooldownMillis() : config.defaultInteractCooldownMillis();
        if (cooldownMillis > 0) {
            CooldownKey key = new CooldownKey(player.getUniqueId(), npcId);
            long now = System.currentTimeMillis();
            Long readyAt = cooldowns.get(key);
            if (readyAt != null && now < readyAt) {
                if (policy.cooldownMessage() != null) player.sendActionBar(policy.cooldownMessage());
                return false;
            }
            cooldowns.put(key, now + cooldownMillis);
        }
        return true;
    }

    /** Drops a disconnected player's cooldown state. */
    public void forget(UUID playerId) {
        cooldowns.keySet().removeIf(key -> key.playerId().equals(playerId));
    }

    private void runAction(Player player, NpcAction action) {
        switch (action) {
            case NpcAction.RunCommand command -> player.performCommand(command.command());
            case NpcAction.OpenDialogue dialogue -> dialogueService.open(player, dialogue.dialogueId());
            case NpcAction.Custom custom -> extensions.run(player, custom.verb(), custom.arg());
            case NpcAction.GotoNode ignored -> {
            }
            case NpcAction.Close ignored -> {
            }
        }
    }

    @Override
    public void registerHandler(String npcId, NpcInteractionHandler handler) {
        handlers.put(npcId, handler);
    }

    @Override
    public void unregisterHandler(String npcId) {
        handlers.remove(npcId);
    }

    @Override
    public Collection<String> definedNpcIds() {
        return List.copyOf(config.npcs().keySet());
    }

    @Override
    public void registerDialogueCondition(String prefix, DialogueConditionResolver resolver) {
        extensions.registerCondition(prefix, resolver);
    }

    @Override
    public void unregisterDialogueCondition(String prefix) {
        extensions.unregisterCondition(prefix);
    }

    @Override
    public void registerDialogueAction(String verb, DialogueActionHandler handler) {
        extensions.registerAction(verb, handler);
    }

    @Override
    public void unregisterDialogueAction(String verb) {
        extensions.unregisterAction(verb);
    }

    @Override
    public Optional<String> npcAt(int entityId) {
        return renderer.npcAt(entityId);
    }
}
