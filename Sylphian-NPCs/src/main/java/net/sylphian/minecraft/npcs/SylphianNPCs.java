package net.sylphian.minecraft.npcs;

import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.event.PacketListenerCommon;
import dev.jorel.commandapi.CommandAPI;
import net.kyori.adventure.text.Component;
import net.sylphian.minecraft.npcs.api.NpcProvider;
import net.sylphian.minecraft.npcs.command.SylphianNpcsCommand;
import net.sylphian.minecraft.npcs.config.ContentLoader;
import net.sylphian.minecraft.npcs.config.Issue;
import net.sylphian.minecraft.npcs.config.NpcConfig;
import net.sylphian.minecraft.npcs.config.NpcContentValidator;
import net.sylphian.minecraft.npcs.config.Validation;
import net.sylphian.minecraft.npcs.dialogue.DialogueExtensions;
import net.sylphian.minecraft.npcs.dialogue.DialogueService;
import net.sylphian.minecraft.npcs.listener.NpcPacketListener;
import net.sylphian.minecraft.npcs.listener.NpcViewListener;
import net.sylphian.minecraft.npcs.movement.NpcPositionController;
import net.sylphian.minecraft.npcs.movement.ScheduleStatus;
import net.sylphian.minecraft.npcs.placeholder.PapiPlaceholderBridge;
import net.sylphian.minecraft.npcs.placeholder.PlaceholderResolver;
import net.sylphian.minecraft.npcs.render.NpcRenderer;
import net.sylphian.minecraft.npcs.render.SkinService;
import net.sylphian.minecraft.npcs.service.NpcService;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.HandlerList;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;
import org.jspecify.annotations.Nullable;

import java.io.File;
import java.util.List;

/**
 * Main plugin class for Sylphian-NPCs.
 *
 * <p>Renders config-defined NPCs per player via PacketEvents, dispatches
 * right-click interactions to registered handlers or config actions, and drives
 * native dialog screens. Exposes {@link NpcProvider} for other modules.</p>
 */
public final class SylphianNPCs extends JavaPlugin {

    /** The showcase NPC files written on first run. Every {@code npcs/} resource must be listed. */
    static final List<String> DEFAULT_NPC_FILES = List.of(
            "_shared.yml", "sage.yml", "elder.yml", "knight.yml", "warden-golem.yml", "statue.yml");

    private DialogueService dialogueService;
    private NpcRenderer renderer;
    private NpcPositionController positionController;
    private NpcService service;
    private NpcConfig currentConfig;
    private SkinService skinService;
    private DialogueExtensions extensions;

    private @Nullable NpcPacketListener npcPacketListener;
    private @Nullable PacketListenerCommon packetListener;
    private @Nullable NpcViewListener viewListener;
    private @Nullable BukkitTask lookTask;
    private @Nullable BukkitTask positionTask;

    private List<ContentLoader.Duplicate> lastDuplicates = List.of();

    @Override
    public void onEnable() {
        saveDefaultConfig();
        saveDefaultContent();

        NpcConfig config;
        try {
            ContentLoader.LoadResult result = ContentLoader.merge(getConfig(), getDataFolder(), getLogger());
            lastDuplicates = result.duplicates();
            config = NpcConfig.from(result.merged(), getLogger());
        } catch (Exception e) {
            getLogger().severe("Failed to parse NPC config, disabling plugin: " + e.getMessage());
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        currentConfig = config;
        Validation.log(NpcContentValidator.validate(config, lastDuplicates), getLogger(), "Sylphian-NPCs content");

        skinService = new SkinService(this);
        PlaceholderResolver resolver = getServer().getPluginManager().getPlugin("PlaceholderAPI") != null
                ? new PapiPlaceholderBridge() : null;
        extensions = new DialogueExtensions(getLogger());
        dialogueService = new DialogueService(this, config.dialogues(), extensions, resolver);
        renderer = new NpcRenderer(skinService, config, getLogger());
        renderer.build();
        positionController = new NpcPositionController(renderer);
        positionController.build();
        service = new NpcService(renderer, dialogueService, extensions, config);
        NpcProvider.register(service);

        boolean debug = getConfig().getBoolean("debug", false);
        dialogueService.setDebug(debug);
        npcPacketListener = new NpcPacketListener(this, service);
        npcPacketListener.setDebug(debug);
        packetListener = PacketEvents.getAPI().getEventManager().registerListener(npcPacketListener);

        viewListener = new NpcViewListener(this, renderer, npcPacketListener, dialogueService, service);
        getServer().getPluginManager().registerEvents(viewListener, this);

        new SylphianNpcsCommand(this).register();

        for (Player player : getServer().getOnlinePlayers()) {
            renderer.spawnAllFor(player);
        }
        startLookTask();
        startPositionTask();
    }

    /**
     * Rebuilds NPCs, placements, and dialogues from disk and re-renders for online
     * players. A bad edit keeps the previous configuration and reports the failure.
     *
     * @param sender the command sender to notify of the outcome
     * @return true if the new configuration was applied
     */
    public boolean reload(CommandSender sender) {
        try {
            reloadConfig();
            ContentLoader.LoadResult result = ContentLoader.merge(getConfig(), getDataFolder(), getLogger());
            lastDuplicates = result.duplicates();
            NpcConfig newConfig = NpcConfig.from(result.merged(), getLogger());

            List<Issue> issues = NpcContentValidator.validate(newConfig, lastDuplicates);
            Validation.log(issues, getLogger(), "Sylphian-NPCs content");
            if (getConfig().getBoolean("strict-validation", false) && Validation.hasErrors(issues)) {
                sender.sendMessage(SylphianNpcsCommand.MINI.deserialize("<red>Reload rejected: "
                        + Validation.errorCount(issues)
                        + " content error(s). Fix them or run /sylphian-npcs validate. Previous config kept."));
                return false;
            }

            dialogueService.closeAll();
            renderer.reload(newConfig);
            positionController.build();
            service.updateConfig(newConfig);
            currentConfig = newConfig;
            dialogueService.updateDialogues(newConfig.dialogues());
            extensions.clearWarnings();

            boolean debug = getConfig().getBoolean("debug", false);
            dialogueService.setDebug(debug);
            if (npcPacketListener != null) {
                npcPacketListener.setDebug(debug);
            }

            for (Player player : getServer().getOnlinePlayers()) {
                renderer.spawnAllFor(player);
            }
            restartLookTask();
            restartPositionTask();

            sender.sendMessage(SylphianNpcsCommand.MINI.deserialize("<green>Sylphian-NPCs configuration reloaded."));
            return true;
        } catch (Exception e) {
            String reason = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            getLogger().severe("Reload failed, keeping previous configuration: " + reason);
            sender.sendMessage(SylphianNpcsCommand.MINI
                    .deserialize("<red>Reload failed, keeping previous configuration: ")
                    .append(Component.text(reason)));
            return false;
        }
    }

    @Override
    public void onDisable() {
        if (lookTask != null) {
            lookTask.cancel();
            lookTask = null;
        }
        if (positionTask != null) {
            positionTask.cancel();
            positionTask = null;
        }
        if (packetListener != null) {
            PacketEvents.getAPI().getEventManager().unregisterListener(packetListener);
            packetListener = null;
        }
        npcPacketListener = null;
        if (viewListener != null) {
            HandlerList.unregisterAll(viewListener);
            viewListener = null;
        }
        if (dialogueService != null) {
            dialogueService.closeAll();
        }
        if (renderer != null) {
            renderer.shutdown();
        }
        if (skinService != null) {
            skinService.close();
            skinService = null;
        }
        CommandAPI.unregister("sylphian-npcs", true);
        NpcProvider.unregister();
    }

    /**
     * Validates the currently loaded content.
     *
     * @return every finding, ERRORs and WARNs; empty when the content is clean
     */
    public List<Issue> validateContent() {
        return NpcContentValidator.validate(currentConfig, lastDuplicates);
    }

    /** @return the live state of every scheduled NPC, for the schedule debug command */
    public List<ScheduleStatus> scheduleStatus() {
        return positionController.scheduleStatus();
    }

    /** @return the currently loaded content, for commands that inspect authored schedules */
    public NpcConfig currentConfig() {
        return currentConfig;
    }

    private void saveDefaultContent() {
        if (!new File(getDataFolder(), "npcs").exists()) {
            for (String file : DEFAULT_NPC_FILES) {
                saveResource("npcs/" + file, false);
            }
        }
    }

    private void startLookTask() {
        if (renderer.anyLookAtPlayers()) {
            lookTask = getServer().getScheduler().runTaskTimer(this, renderer::tickLook, 20L, 10L);
        }
    }

    private void restartLookTask() {
        if (lookTask != null) {
            lookTask.cancel();
            lookTask = null;
        }
        startLookTask();
    }

    private void startPositionTask() {
        if (positionController.anyMovers()) {
            positionTask = getServer().getScheduler().runTaskTimer(this, positionController::tick, 20L, 2L);
        }
    }

    private void restartPositionTask() {
        if (positionTask != null) {
            positionTask.cancel();
            positionTask = null;
        }
        startPositionTask();
    }
}
