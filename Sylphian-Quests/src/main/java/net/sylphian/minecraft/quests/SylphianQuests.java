package net.sylphian.minecraft.quests;

import dev.jorel.commandapi.CommandAPI;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.sylphian.minecraft.database.DatabaseService;
import net.sylphian.minecraft.npcs.api.DialogueActionHandler;
import net.sylphian.minecraft.npcs.api.DialogueConditionResolver;
import net.sylphian.minecraft.npcs.api.NpcAPI;
import net.sylphian.minecraft.npcs.api.NpcProvider;
import net.sylphian.minecraft.quests.api.ObjectiveServices;
import net.sylphian.minecraft.quests.api.QuestObjectiveRegistry;
import net.sylphian.minecraft.quests.api.QuestProvider;
import net.sylphian.minecraft.quests.item.QuestItemMatcher;
import net.sylphian.minecraft.quests.bridge.EconomyAccess;
import net.sylphian.minecraft.quests.bridge.EconomyBridge;
import net.sylphian.minecraft.quests.bridge.ItemsAccess;
import net.sylphian.minecraft.quests.bridge.ItemsBridge;
import net.sylphian.minecraft.quests.bridge.SkillsAccess;
import net.sylphian.minecraft.quests.bridge.SkillsBridge;
import net.sylphian.minecraft.quests.command.QuestsCommand;
import net.sylphian.minecraft.quests.command.SylphianQuestsCommand;
import net.sylphian.minecraft.quests.config.ContentLoader;
import net.sylphian.minecraft.quests.config.Issue;
import net.sylphian.minecraft.quests.config.PluginSettings;
import net.sylphian.minecraft.quests.config.QuestConfig;
import net.sylphian.minecraft.quests.config.QuestContentValidator;
import net.sylphian.minecraft.quests.config.Validation;
import net.sylphian.minecraft.quests.db.migrations.Migration001CreateQuestActive;
import net.sylphian.minecraft.quests.db.migrations.Migration002CreateQuestProgress;
import net.sylphian.minecraft.quests.db.migrations.Migration003CreateQuestCompletions;
import net.sylphian.minecraft.quests.db.migrations.Migration004CreateQuestFlags;
import net.sylphian.minecraft.quests.db.migrations.Migration005CreatePendingRewards;
import net.sylphian.minecraft.quests.db.repositories.QuestRepository;
import net.sylphian.minecraft.quests.dialogue.PaperScreenRenderer;
import net.sylphian.minecraft.quests.listener.QuestJoinListener;
import net.sylphian.minecraft.quests.listener.QuestKillListener;
import net.sylphian.minecraft.quests.listener.QuestReachListener;
import net.sylphian.minecraft.quests.service.ObjectiveEvaluator;
import net.sylphian.minecraft.quests.service.QuestGraph;
import net.sylphian.minecraft.quests.service.QuestService;
import net.sylphian.minecraft.quests.service.RewardService;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.plugin.PluginManager;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Main plugin class for Sylphian-Quests.
 *
 * <p>Loads config-defined quests, persists progress and completions, and delivers
 * quests through Sylphian-NPCs givers using native dialog screens. Rewards and item
 * objectives integrate with Sylphian-Items, Economy, and Skills when present.</p>
 */
public final class SylphianQuests extends JavaPlugin {

    private static final MiniMessage MINI = MiniMessage.miniMessage();

    private QuestService service;
    private PluginSettings settings = PluginSettings.DEFAULT;
    private final List<Listener> listeners = new ArrayList<>();
    private final Set<String> registeredGivers = new HashSet<>();
    private final Map<String, DialogueConditionResolver> dialogueConditions = new LinkedHashMap<>();
    private final Map<String, DialogueActionHandler> dialogueActions = new LinkedHashMap<>();
    private boolean skillsMissing;
    private ItemsAccess items;
    private List<ContentLoader.Duplicate> lastDuplicates = List.of();
    private List<ContentLoader.Rejection> lastRejections = List.of();
    private boolean contentBuildScheduled;
    private boolean contentBuilt;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        saveDefaultContent();
        settings = PluginSettings.from(getConfig());

        if (DatabaseService.getJdbi() == null) {
            getLogger().severe("Sylphian-Database is not initialised; disabling plugin.");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        if (!NpcProvider.isAvailable()) {
            getLogger().severe("Sylphian-NPCs is not available; disabling plugin.");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        DatabaseService.registerMigrations(List.of(
                new Migration001CreateQuestActive(),
                new Migration002CreateQuestProgress(),
                new Migration003CreateQuestCompletions(),
                new Migration004CreateQuestFlags(),
                new Migration005CreatePendingRewards()));
        DatabaseService.runMigrations("Sylphian-Quests", getLogger());

        Services services = detectBridges();
        QuestRepository repository = new QuestRepository(DatabaseService.getJdbi(), DatabaseService.getExecutor());
        service = new QuestService(
                task -> getServer().getScheduler().runTask(this, task),
                getServer()::getPlayer,
                new PaperScreenRenderer(this),
                event -> getServer().getPluginManager().callEvent(event),
                getLogger(), repository, services.evaluator(), services.rewards(), QuestConfig.EMPTY);

        QuestProvider.register(service);
        QuestObjectiveRegistry.setChangeListener(this::scheduleContentBuild);

        // other content modules register their item providers and objective kinds during their own
        // onEnable, which runs after this one; content is built on the first tick so every
        // cross-module reference resolves against a fully enabled server
        scheduleContentBuild();

        registerDialogueProviders();

        listeners.add(new QuestJoinListener(service));
        listeners.add(new QuestKillListener(service));
        listeners.add(new QuestReachListener(service));
        for (Listener listener : listeners) {
            getServer().getPluginManager().registerEvents(listener, this);
        }

        new QuestsCommand(service).register();
        new SylphianQuestsCommand(this, service).register();

        getLogger().info("Sylphian-Quests enabled!");
    }

    /**
     * Rebuilds quests from disk and re-registers giver handlers. A bad edit keeps the
     * previous configuration and reports the failure.
     *
     * @param sender the command sender to notify of the outcome
     * @return true if the new configuration was applied
     */
    public boolean reload(CommandSender sender) {
        try {
            reloadConfig();
            settings = PluginSettings.from(getConfig());
            LoadedContent loaded = load();
            Validation.log(loaded.issues(), getLogger(), "Sylphian-Quests content");
            if (settings.strictValidation() && Validation.hasErrors(loaded.issues())) {
                sender.sendMessage(MINI.deserialize("<red>Reload rejected: " + Validation.errorCount(loaded.issues())
                        + " content error(s). Fix them or run /sylphian-quests validate. Previous config kept."));
                return false;
            }

            apply(loaded);
            sender.sendMessage(MINI.deserialize("<green>Sylphian-Quests configuration reloaded."));
            return true;
        } catch (Exception e) {
            String reason = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            getLogger().severe("Reload failed, keeping previous configuration: " + reason);
            sender.sendMessage(MINI.deserialize("<red>Reload failed, keeping previous configuration: ")
                    .append(Component.text(reason)));
            return false;
        }
    }

    /**
     * Schedules the single next-tick content build. Startup and any objective-kind registrations
     * coalesce into one pass, so the content is read from disk once and exactly one validation
     * report describes the final configuration.
     */
    private void scheduleContentBuild() {
        if (contentBuildScheduled || service == null || !isEnabled()) return;
        contentBuildScheduled = true;
        getServer().getScheduler().runTask(this, this::buildContent);
    }

    /**
     * Builds and applies the content. A failure during the startup build disables the plugin
     * rather than leaving it running with no quests; a later one keeps the previous configuration.
     * Under {@code strict-validation}, content errors are treated the same way as a parse failure,
     * so an edit is judged identically here and on {@code /sylphian-quests reload}.
     */
    private void buildContent() {
        contentBuildScheduled = false;
        LoadedContent loaded;
        try {
            loaded = load();
        } catch (Exception e) {
            if (contentBuilt) {
                getLogger().warning("Failed to rebuild quests, keeping the previous configuration: " + e.getMessage());
            } else {
                getLogger().severe("Failed to parse quest config, disabling plugin: " + e.getMessage());
                getServer().getPluginManager().disablePlugin(this);
            }
            return;
        }
        Validation.log(loaded.issues(), getLogger(), "Sylphian-Quests content");
        if (settings.strictValidation() && Validation.hasErrors(loaded.issues())) {
            if (contentBuilt) {
                getLogger().warning(Validation.errorCount(loaded.issues())
                        + " content error(s) under strict-validation; keeping the previous configuration.");
            } else {
                getLogger().severe(Validation.errorCount(loaded.issues())
                        + " content error(s) under strict-validation; disabling plugin.");
                getServer().getPluginManager().disablePlugin(this);
            }
            return;
        }
        apply(loaded);

        if (!contentBuilt) {
            contentBuilt = true;
            // a hot reload enables the plugin with players already online; a startup build has none
            for (Player player : getServer().getOnlinePlayers()) {
                service.seed(player.getUniqueId());
            }
        }
    }

    /** Freshly parsed content with its findings and the soft deps it was validated against. */
    private record LoadedContent(QuestConfig config, List<Issue> issues, Services services) {}

    /**
     * Re-detects the soft deps, then reads, parses, and validates the content from disk, leaving
     * the live configuration and giver registrations untouched. Callers decide whether to
     * {@link #apply(LoadedContent)} the result.
     *
     * @return the parsed content, its findings, and the services to swap in alongside it
     * @throws RuntimeException if the content cannot be read or parsed at all
     */
    private LoadedContent load() {
        Services services = detectBridges();
        ContentLoader.LoadResult result = ContentLoader.merge(getConfig(), getDataFolder(), getLogger());
        lastDuplicates = result.duplicates();
        lastRejections = result.rejections();
        QuestConfig config = QuestConfig.from(result.merged(), getLogger());
        return new LoadedContent(config, validate(config), services);
    }

    /** Swaps in freshly loaded content and re-registers the giver handlers it declares. */
    private void apply(LoadedContent loaded) {
        service.updateBridges(loaded.services().evaluator(), loaded.services().rewards());
        service.updateConfig(loaded.config());
        registerGivers(loaded.config());
    }

    /**
     * Registers the dialogue conditions and actions this plugin contributes to Sylphian-NPCs.
     * {@link #unregisterDialogueProviders()} tears down exactly the entries these maps hold.
     */
    private void registerDialogueProviders() {
        if (!NpcProvider.isAvailable()) return;

        dialogueConditions.put("quest-complete", (player, arg) -> service.conditionHolds(player, "quest-complete:" + arg));
        dialogueConditions.put("quest-active", (player, arg) -> service.conditionHolds(player, "quest-active:" + arg));
        dialogueConditions.put("flag", (player, arg) -> service.conditionHolds(player, "flag:" + arg));
        dialogueConditions.put("permission", (player, arg) -> player.hasPermission(arg));
        dialogueConditions.put("has-item", (player, arg) -> QuestItemMatcher.count(player, arg) > 0);
        // whole-expression escape hatch: NPCs dispatch on the prefix before the colon, so a
        // combinator like and(...) can only reach the shared grammar through a prefix of its own
        dialogueConditions.put("cond", service::conditionHolds);

        dialogueActions.put("set-flag", service::setFlagArg);
        dialogueActions.put("start-quest", (player, arg) -> service.startQuest(player, arg));

        NpcAPI npc = NpcProvider.get();
        dialogueConditions.forEach(npc::registerDialogueCondition);
        dialogueActions.forEach(npc::registerDialogueAction);
    }

    private void unregisterDialogueProviders() {
        if (NpcProvider.isAvailable()) {
            NpcAPI npc = NpcProvider.get();
            dialogueConditions.keySet().forEach(npc::unregisterDialogueCondition);
            dialogueActions.keySet().forEach(npc::unregisterDialogueAction);
        }
        dialogueConditions.clear();
        dialogueActions.clear();
    }

    @Override
    public void onDisable() {
        QuestObjectiveRegistry.setChangeListener(null);
        QuestProvider.unregister();

        if (NpcProvider.isAvailable()) {
            NpcAPI npc = NpcProvider.get();
            for (String giver : registeredGivers) {
                npc.unregisterHandler(giver);
            }
        }
        registeredGivers.clear();
        unregisterDialogueProviders();

        for (Listener listener : listeners) {
            HandlerList.unregisterAll(listener);
        }
        listeners.clear();

        CommandAPI.unregister("quests", true);
        CommandAPI.unregister("sylphian-quests", true);

        getLogger().info("Sylphian-Quests disabled!");
    }

    /**
     * Validates the currently loaded content.
     *
     * @return every finding, ERRORs and WARNs; empty when the content is clean
     */
    public List<Issue> validateContent() {
        return validate(service.config());
    }

    private List<Issue> validate(QuestConfig config) {
        Set<String> knownNpcIds = NpcProvider.isAvailable()
                ? new HashSet<>(NpcProvider.get().definedNpcIds()) : Set.of();
        return QuestContentValidator.validate(
                config, new QuestGraph(config), knownNpcIds,
                items != null ? items::exists : null,
                !skillsMissing, lastDuplicates, lastRejections);
    }

    private void saveDefaultContent() {
        if (!new File(getDataFolder(), "chains").exists()) {
            saveResource("chains/gathering-intro.yml", false);
            saveResource("chains/trials.yml", false);
            saveResource("chains/wardens-ledger.yml", false);
        }
        if (!new File(getDataFolder(), "templates").exists()) {
            saveResource("templates/rewards.yml", false);
        }
    }

    /** The objective/reward services, rebuilt whenever soft deps are (re-)detected. */
    private record Services(ObjectiveEvaluator evaluator, RewardService rewards) {}

    /** Detects the optional Items/Economy/Skills plugins and builds the services; called on enable and reload. */
    private Services detectBridges() {
        PluginManager pm = getServer().getPluginManager();
        items = pm.getPlugin("Sylphian-Items") != null ? new ItemsBridge() : null;
        EconomyAccess economy = pm.getPlugin("Sylphian-Economy") != null ? new EconomyBridge() : null;
        SkillsAccess skills = pm.getPlugin("Sylphian-Skills") != null ? new SkillsBridge() : null;
        skillsMissing = skills == null;
        return new Services(new ObjectiveEvaluator(new ObjectiveServices(skills)),
                new RewardService(getLogger(), items, economy, skills));
    }

    private void registerGivers(QuestConfig config) {
        for (String giver : registeredGivers) {
            NpcProvider.get().unregisterHandler(giver);
        }
        registeredGivers.clear();
        for (String giver : config.giverNpcIds()) {
            NpcProvider.get().registerHandler(giver, service::onGiverClicked);
            registeredGivers.add(giver);
        }
    }
}
