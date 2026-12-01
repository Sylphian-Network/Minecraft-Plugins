package net.sylphian.minecraft.quests.service;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.sylphian.minecraft.quests.api.QuestAPI;
import net.sylphian.minecraft.quests.api.QuestObjective;
import net.sylphian.minecraft.quests.api.TurnInResult;
import net.sylphian.minecraft.quests.config.QuestConfig;
import net.sylphian.minecraft.quests.config.QuestDefinition;
import net.sylphian.minecraft.quests.config.QuestReward;
import net.sylphian.minecraft.quests.config.QuestRewardEntry;
import net.sylphian.minecraft.quests.config.QuestlineDefinition;
import net.sylphian.minecraft.quests.config.QuestlineStep;
import net.sylphian.minecraft.quests.db.api.IQuestRepository;
import net.sylphian.minecraft.quests.db.models.PendingReward;
import net.sylphian.minecraft.quests.dialogue.ScreenButton;
import net.sylphian.minecraft.quests.dialogue.ScreenRenderer;
import net.sylphian.minecraft.quests.event.QuestAcceptedEvent;
import net.sylphian.minecraft.quests.event.QuestCompletedEvent;
import net.sylphian.minecraft.quests.objective.ReachObjective;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.jspecify.annotations.Nullable;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * The quest brain: owns the loaded config, a per-online-player state cache, the NPC
 * giver hook, and the accept / progress / turn-in flows. The database is the source
 * of truth; the cache is a main-thread render/early-exit snapshot seeded on join.
 */
public final class QuestService implements QuestAPI {

    private static final MiniMessage MINI = MiniMessage.miniMessage();
    private static final PlainTextComponentSerializer PLAIN = PlainTextComponentSerializer.plainText();

    private final MainThreadExecutor mainThread;
    private final PlayerLookup players;
    private final ScreenRenderer screens;
    private final EventPublisher events;
    private final Logger logger;
    private final IQuestRepository repository;
    private volatile ObjectiveEvaluator evaluator;
    private volatile RewardService rewards;

    private final ConcurrentHashMap<UUID, PlayerQuestState> cache = new ConcurrentHashMap<>();
    private final Set<UUID> loading = ConcurrentHashMap.newKeySet();
    private final Set<String> completing = ConcurrentHashMap.newKeySet();

    private volatile QuestConfig config;
    private volatile QuestGraph graph;

    public QuestService(MainThreadExecutor mainThread, PlayerLookup players, ScreenRenderer screens,
                        EventPublisher events, Logger logger, IQuestRepository repository,
                        ObjectiveEvaluator evaluator, RewardService rewards, QuestConfig config) {
        this.mainThread = mainThread;
        this.players = players;
        this.screens = screens;
        this.events = events;
        this.logger = logger;
        this.repository = repository;
        this.evaluator = evaluator;
        this.rewards = rewards;
        this.config = config;
        this.graph = new QuestGraph(config);
    }

    public QuestConfig config() {
        return config;
    }

    /** Swaps in reloaded config and rebuilds the availability graph. */
    public void updateConfig(QuestConfig updated) {
        this.config = updated;
        this.graph = new QuestGraph(updated);
    }

    /** Swaps in objective/reward services rebuilt against freshly re-detected soft deps. */
    public void updateBridges(ObjectiveEvaluator evaluator, RewardService rewards) {
        this.evaluator = evaluator;
        this.rewards = rewards;
    }

    /**
     * Loads a player's quest state into the cache, deduplicating in-flight loads. The
     * cache write runs on the main thread and is skipped if the player went offline first.
     */
    public void seed(UUID uuid) {
        load(uuid, true);
    }

    /**
     * Reads a player's state into the cache.
     *
     * @param arriving true on join, to also re-check reach objectives and hand over owed
     *                 rewards; false when only the cache itself needs restoring
     */
    private void load(UUID uuid, boolean arriving) {
        if (!loading.add(uuid)) return;
        repository.load(uuid).whenComplete((snapshot, error) -> {
            if (error != null) {
                loading.remove(uuid);
                logger.log(Level.WARNING, "Failed to load quest state for " + uuid, error);
                return;
            }
            mainThread.run(() -> {
                try {
                    Player player = players.find(uuid);
                    if (player == null) return;
                    cache.put(uuid, PlayerQuestState.from(snapshot));
                    if (!arriving) return;
                    // re-check reach so a direct login into a target dimension still marks it
                    onReach(player, player.getWorld());
                    deliverQueued(uuid);
                } finally {
                    loading.remove(uuid);
                }
            });
        });
    }

    /** Drops a player's cached state on quit. */
    public void forget(UUID uuid) {
        cache.remove(uuid);
    }

    /**
     * NPC interaction hook: shows the appropriate quest dialog for a giver NPC.
     *
     * @return true if a quest dialog was shown, suppressing the NPC's config dialogue
     */
    public boolean onGiverClicked(Player player, String npcId) {
        PlayerQuestState state = cache.get(player.getUniqueId());
        if (state == null) {
            seed(player.getUniqueId());
            return false;
        }
        List<QuestDefinition> quests = config.forGiver(npcId);
        for (QuestDefinition quest : quests) {
            if (state.isActive(quest.id()) && allSatisfied(player, quest, state)) {
                openTurnIn(player, quest, state);
                return true;
            }
        }
        for (QuestDefinition quest : quests) {
            if (state.isActive(quest.id())) {
                openProgress(player, quest, state);
                return true;
            }
        }
        for (QuestDefinition quest : quests) {
            if (isAvailable(player, quest, state)) {
                openOffer(player, quest, state);
                return true;
            }
        }
        return false;
    }

    /** Opens the player's quest log dialog, listing only active quests (accepting still requires the giver NPC). */
    public void showLog(Player player) {
        PlayerQuestState state = cache.get(player.getUniqueId());
        if (state == null) {
            seed(player.getUniqueId());
            player.sendActionBar(MINI.deserialize("<gray>Loading your quests, try again in a moment."));
            return;
        }
        List<ScreenButton> buttons = new ArrayList<>();
        for (QuestDefinition quest : config.quests().values()) {
            if (!state.isActive(quest.id())) continue;
            boolean ready = allSatisfied(player, quest, state);
            Component label = quest.name().append(MINI.deserialize(ready ? " <green>(ready)" : " <yellow>(active)"));
            buttons.add(new ScreenButton(label, () -> {
                PlayerQuestState current = currentState(player);
                if (current == null) {
                    stateUnavailable(player);
                    return;
                }
                // re-evaluate on click: readiness can change while the log is open
                if (allSatisfied(player, quest, current)) {
                    openTurnIn(player, quest, current);
                } else {
                    openProgress(player, quest, current);
                }
            }));
        }
        List<Component> body = new ArrayList<>();
        if (buttons.isEmpty()) {
            body.add(MINI.deserialize("<gray>You have no active quests. Talk to a quest giver to accept one."));
        } else {
            body.add(MINI.deserialize("<gray>Select a quest to view its details."));
        }
        buttons.add(new ScreenButton(MINI.deserialize("<gray>Close"), player::closeDialog));
        show(player, MINI.deserialize("<gold>Quests"), body, buttons);
    }

    /**
     * Plain-text questline tree for a console sender.
     *
     * @param questlineId a single questline to show, or null for all
     * @return one line per questline header, requires note, and step
     */
    public List<String> treeText(@Nullable String questlineId) {
        List<String> out = new ArrayList<>();
        for (QuestlineDefinition line : config.questlines().values()) {
            if (questlineId != null && !line.id().equals(questlineId)) continue;
            out.add("Questline: " + line.id() + " (" + PLAIN.serialize(line.name()) + ")");
            if (!line.requires().isEmpty()) {
                out.add("  requires questlines: " + String.join(", ", line.requires()));
            }
            for (QuestlineStep step : line.steps().values()) {
                String arrow = step.next().isEmpty() ? " (end)"
                        : " -> " + step.next().stream().map(branch ->
                                branch.condition() == null ? branch.to() : branch.to() + " [" + branch.condition() + "]")
                        .collect(java.util.stream.Collectors.joining(", "));
                out.add("  - " + step.questId() + arrow);
            }
        }
        if (out.isEmpty()) {
            out.add(questlineId != null ? "No questline '" + questlineId + "'." : "No questlines defined.");
        }
        return out;
    }

    /**
     * Opens the in-game questline tree dialog, each step annotated with the viewer's
     * completion state.
     *
     * @param questlineId a single questline to show, or null for all
     */
    public void openTree(Player player, @Nullable String questlineId) {
        PlayerQuestState state = cache.get(player.getUniqueId());
        List<Component> body = new ArrayList<>();
        for (QuestlineDefinition line : config.questlines().values()) {
            if (questlineId != null && !line.id().equals(questlineId)) continue;
            if (!body.isEmpty()) body.add(Component.empty());
            body.add(MINI.deserialize("<gold>").append(line.name()));
            if (!line.requires().isEmpty()) {
                body.add(MINI.deserialize("<gray>requires: <white>" + String.join(", ", line.requires())));
            }
            for (String questId : line.steps().keySet()) {
                body.add(treeStepLine(player, questId, state));
            }
        }
        if (body.isEmpty()) {
            body.add(MINI.deserialize(questlineId != null
                    ? "<gray>No questline '" + questlineId + "'."
                    : "<gray>No questlines are defined."));
        }
        show(player, MINI.deserialize("<gold>Questlines"), body,
                List.of(new ScreenButton(MINI.deserialize("<gray>Close"), player::closeDialog)));
    }

    private Component treeStepLine(@Nullable Player viewer, String questId, @Nullable PlayerQuestState state) {
        QuestDefinition quest = config.quests().get(questId);
        String colour;
        String status;
        if (quest == null) {
            colour = "<red>";
            status = "missing";
        } else if (state != null && state.isCompleted(questId)) {
            colour = "<green>";
            status = "done";
        } else if (state != null && state.isActive(questId)) {
            colour = "<yellow>";
            status = "active";
        } else if (state != null && graph.isAvailable(viewer, quest, state)) {
            colour = "<white>";
            status = "available";
        } else {
            colour = "<gray>";
            status = "locked";
        }
        Component name = quest != null ? quest.name() : Component.text(questId);
        return MINI.deserialize(colour + "• ").append(name).append(MINI.deserialize(" <dark_gray>(" + status + ")"));
    }

    /**
     * Clears all state for a quest (admin reset) and refreshes the cache if online.
     *
     * @return a future completed on the main thread once the cache has been cleared
     */
    public CompletableFuture<Void> reset(UUID uuid, String questId) {
        QuestDefinition quest = config.quests().get(questId);
        // clearing the flags the quest writes lets the choice it recorded be made again; flags
        // written by NPC dialogue are invisible here and stay until cleared explicitly
        Set<String> flagKeys = quest == null ? Set.of() : quest.writtenFlags();
        CompletableFuture<Void> done = new CompletableFuture<>();
        repository.reset(uuid, questId, flagKeys).whenComplete((ignored, error) -> mainThread.run(() -> {
            if (error != null) {
                done.completeExceptionally(error);
                return;
            }
            PlayerQuestState state = cache.get(uuid);
            if (state != null) {
                state.clear(questId);
                flagKeys.forEach(state::clearFlag);
            }
            done.complete(null);
        }));
        return done;
    }

    @Override
    public @Nullable String flag(Player player, String key) {
        PlayerQuestState state = cache.get(player.getUniqueId());
        return state == null ? null : state.flag(key);
    }

    @Override
    public void setFlag(Player player, String key, String value) {
        PlayerQuestState state = cache.get(player.getUniqueId());
        if (state != null) state.setFlag(key, value);
        logAndResync(repository.setFlag(player.getUniqueId(), key, value), player.getUniqueId(),
                "set flag '" + key + "' for " + player.getUniqueId());
    }

    /** @return every flag set on the player, or empty when their state is not loaded */
    public Map<String, String> flags(Player player) {
        PlayerQuestState state = cache.get(player.getUniqueId());
        return state == null ? Map.of() : state.flags();
    }

    @Override
    public void clearFlag(Player player, String key) {
        PlayerQuestState state = cache.get(player.getUniqueId());
        if (state != null) state.clearFlag(key);
        logAndResync(repository.clearFlag(player.getUniqueId(), key), player.getUniqueId(),
                "clear flag '" + key + "' for " + player.getUniqueId());
    }

    /** Sets a flag from a {@code key} or {@code key=value} argument (missing value defaults to "true"). */
    public void setFlagArg(Player player, String arg) {
        int eq = arg.indexOf('=');
        String key = (eq < 0 ? arg : arg.substring(0, eq)).trim();
        String value = eq < 0 ? "true" : arg.substring(eq + 1).trim();
        if (!key.isEmpty()) setFlag(player, key, value);
    }

    @Override
    public boolean conditionHolds(Player player, String condition) {
        PlayerQuestState state = cache.get(player.getUniqueId());
        return state != null && QuestConditions.test(player, state, condition);
    }

    /**
     * Accepts a quest if it is currently available to the player.
     *
     * @return true if the quest was started
     */
    public boolean startQuest(Player player, String questId) {
        PlayerQuestState state = cache.get(player.getUniqueId());
        QuestDefinition quest = config.quests().get(questId);
        if (state == null || quest == null || !graph.isAvailable(player, quest, state)) return false;
        accept(player, quest);
        return true;
    }

    /**
     * Advances every event-tracked objective on the player's active quests whose type
     * matches {@code typeId} and that accepts {@code token}, capped at the required count.
     * Must run on the main thread.
     */
    @Override
    public void reportProgress(Player player, String typeId, String token, int amount) {
        if (amount <= 0) return;
        PlayerQuestState state = cache.get(player.getUniqueId());
        if (state == null || state.activeQuests().isEmpty()) return;
        for (String questId : state.activeQuests()) {
            QuestDefinition quest = config.quests().get(questId);
            if (quest == null) continue;
            for (QuestObjective objective : quest.objectives()) {
                if (!objective.eventTracked() || !objective.typeId().equals(typeId) || !objective.matches(token)) {
                    continue;
                }
                if (!isObjectiveActive(player, quest, state, objective)) continue;
                int stored = state.progress(questId, objective.id());
                int add = Math.min(amount, objective.requiredCount() - stored);
                if (add <= 0) continue;
                state.addProgress(questId, objective.id(), add);
                logAndResync(repository.incrementProgress(player.getUniqueId(), questId, objective.id(), add),
                        player.getUniqueId(),
                        "increment progress for quest '" + questId + "' objective '" + objective.id()
                                + "' for " + player.getUniqueId());
                notifyProgress(player, quest, objective, state);
            }
        }
    }

    /** World-change / join hook: marks reach objectives whose dimension the player is now in. */
    public void onReach(Player player, World world) {
        PlayerQuestState state = cache.get(player.getUniqueId());
        if (state == null || state.activeQuests().isEmpty()) return;
        for (String questId : state.activeQuests()) {
            QuestDefinition quest = config.quests().get(questId);
            if (quest == null) continue;
            for (QuestObjective objective : quest.objectives()) {
                if (objective instanceof ReachObjective reach
                        && state.progress(questId, objective.id()) < 1 && matchesDimension(world, reach.dimension())
                        && isObjectiveActive(player, quest, state, objective)) {
                    state.setProgress(questId, objective.id(), 1);
                    logAndResync(repository.setProgress(player.getUniqueId(), questId, objective.id(), 1),
                            player.getUniqueId(),
                            "set progress for quest '" + questId + "' objective '" + objective.id()
                                    + "' for " + player.getUniqueId());
                    notifyProgress(player, quest, objective, state);
                }
            }
        }
    }

    private void logOnFailure(CompletableFuture<Void> future, String action) {
        future.exceptionally(error -> {
            logger.log(Level.WARNING, "Failed to " + action, error);
            return null;
        });
    }

    /**
     * Logs a failed state write and resynchronises the player from the database. These writes
     * are issued after the cache has already been mutated, so a failure would otherwise leave
     * the cache asserting progress that was never stored.
     */
    private void logAndResync(CompletableFuture<Void> future, UUID uuid, String action) {
        future.exceptionally(error -> {
            logger.log(Level.WARNING, "Failed to " + action, error);
            mainThread.run(() -> resync(uuid));
            return null;
        });
    }

    /**
     * Drops a player's cached state and reloads it from the source of truth, telling them
     * why their quest screen is about to change under them. Reloads without the join hooks.
     */
    private void resync(UUID uuid) {
        cache.remove(uuid);
        Player player = players.find(uuid);
        if (player == null) return;
        player.sendActionBar(MINI.deserialize(
                "<red>Your quest data could not be saved; reloading it from the server."));
        // no join hooks: replaying the reach check would re-issue the write that just failed,
        // and replaying the reward delivery would race an in-flight one
        load(uuid, false);
    }

    private void openOffer(Player player, QuestDefinition quest, PlayerQuestState state) {
        List<Component> body = new ArrayList<>();
        body.add(quest.description());
        body.addAll(defaulted(quest.dialogue().offer(), "<gray>I have a task for you."));
        if (quest.repeatable() && state.timesCompleted(quest.id()) > 0) {
            body.add(MINI.deserialize("<dark_gray>Completed " + state.timesCompleted(quest.id()) + " time(s) before."));
        }
        body.add(Component.empty());
        body.add(MINI.deserialize("<yellow>Objectives:"));
        body.addAll(objectiveLines(player, quest, state));
        if (!quest.rewards().isEmpty()) {
            body.add(Component.empty());
            body.add(MINI.deserialize("<yellow>Rewards:"));
            body.addAll(rewardLines(quest));
        }
        show(player, quest.name(), body, List.of(
                new ScreenButton(MINI.deserialize("<green>Accept"), () -> accept(player, quest)),
                new ScreenButton(MINI.deserialize("<gray>Decline"), player::closeDialog)));
    }

    private void openProgress(Player player, QuestDefinition quest, PlayerQuestState state) {
        List<Component> body = new ArrayList<>(defaulted(quest.dialogue().progress(), "<gray>How is the task coming along?"));
        body.add(MINI.deserialize("<dark_gray>Accepted " + acceptedAgo(state.startedAt(quest.id())) + "."));
        body.add(Component.empty());
        body.add(MINI.deserialize("<yellow>Objectives:"));
        body.addAll(objectiveLines(player, quest, state));
        show(player, quest.name(), body, List.of(
                new ScreenButton(MINI.deserialize("<red>Abandon"), () -> confirmAbandon(player, quest)),
                new ScreenButton(MINI.deserialize("<gray>Close"), player::closeDialog)));
    }

    private void confirmAbandon(Player player, QuestDefinition quest) {
        List<Component> body = List.of(
                MINI.deserialize("<gray>Give up on this quest? Progress is lost; you can accept it again from "
                        + "the giver. This does not undo any choice it already recorded."));
        show(player, MINI.deserialize("<red>Abandon ").append(quest.name()).append(MINI.deserialize("<red>?")), body,
                List.of(new ScreenButton(MINI.deserialize("<red>Abandon"), () -> abandon(player, quest)),
                        new ScreenButton(MINI.deserialize("<gray>Back"), () -> {
                            PlayerQuestState current = currentState(player);
                            if (current == null) {
                                stateUnavailable(player);
                            } else {
                                openProgress(player, quest, current);
                            }
                        })));
    }

    /**
     * Voluntarily drops an active quest so its giver offers something else. Leaves the flags
     * this quest wrote on accept and any completion history untouched: only an admin reset
     * undoes those, so abandoning cannot re-roll a locked-in story choice for free.
     */
    private void abandon(Player player, QuestDefinition quest) {
        PlayerQuestState state = cache.get(player.getUniqueId());
        if (state == null || !state.isActive(quest.id())) {
            player.closeDialog();
            return;
        }
        state.abandon(quest.id());
        logAndResync(repository.abandon(player.getUniqueId(), quest.id()), player.getUniqueId(),
                "abandon quest '" + quest.id() + "' for " + player.getUniqueId());
        player.sendActionBar(MINI.deserialize("<yellow>Abandoned: ").append(quest.name()));
        player.closeDialog();
    }

    private void openTurnIn(Player player, QuestDefinition quest, PlayerQuestState state) {
        List<Component> body = new ArrayList<>(defaulted(quest.dialogue().turnIn(), "<gray>You have done everything I asked."));
        body.add(Component.empty());
        body.add(MINI.deserialize("<yellow>Objectives:"));
        body.addAll(objectiveLines(player, quest, state));
        show(player, quest.name(), body, List.of(
                new ScreenButton(MINI.deserialize("<green>Complete"), () -> turnIn(player, quest)),
                new ScreenButton(MINI.deserialize("<gray>Later"), player::closeDialog)));
    }

    private void accept(Player player, QuestDefinition quest) {
        PlayerQuestState state = cache.get(player.getUniqueId());
        if (state == null || !isAvailable(player, quest, state)) {
            player.closeDialog();
            return;
        }
        Map<String, Integer> initial = new HashMap<>();
        for (QuestObjective objective : quest.objectives()) {
            if (objective.eventTracked()) {
                int seed = objective instanceof ReachObjective reach
                        && matchesDimension(player.getWorld(), reach.dimension()) ? 1 : 0;
                initial.put(objective.id(), seed);
            }
        }
        state.startActive(quest.id());
        for (Map.Entry<String, Integer> entry : initial.entrySet()) {
            state.setProgress(quest.id(), entry.getKey(), entry.getValue());
        }
        state.apply(quest.onAccept());
        logAndResync(repository.accept(player.getUniqueId(), quest.id(), initial, quest.onAccept()),
                player.getUniqueId(),
                "record acceptance of quest '" + quest.id() + "' for " + player.getUniqueId());
        player.sendActionBar(MINI.deserialize("<green>Quest accepted: ").append(quest.name()));
        events.publish(new QuestAcceptedEvent(player, quest));
        openProgress(player, quest, state);
    }

    /**
     * Turns in a quest: consumes what the objectives require, records the completion and
     * queues its rewards in one transaction, then hands the rewards over. A failed write
     * rolls the consumption back; a shutdown before the rewards are handed over leaves them
     * owed, and the next join delivers them.
     */
    private void turnIn(Player player, QuestDefinition quest) {
        PlayerQuestState state = cache.get(player.getUniqueId());
        if (state == null || !state.isActive(quest.id()) || !allSatisfied(player, quest, state)) {
            if (state != null) openProgress(player, quest, state);
            return;
        }
        UUID uuid = player.getUniqueId();
        String key = uuid + ":" + quest.id();
        // single-shot guard: the Complete button stays clickable, so two fast clicks would
        // otherwise both pass the satisfied check before the first async write lands
        if (!completing.add(key)) return;

        List<Consumer<Player>> rollbacks = new ArrayList<>();
        for (QuestObjective objective : activeObjectives(player, quest, state)) {
            TurnInResult result = evaluator.onTurnIn(player, objective);
            switch (result) {
                case TurnInResult.Applied applied -> {
                    if (applied.rollback() != null) rollbacks.add(applied.rollback());
                }
                case TurnInResult.Refused refused -> {
                    rollBack(player, rollbacks);
                    completing.remove(key);
                    player.sendActionBar(MINI.deserialize("<red>" + MINI.escapeTags(refused.reason())));
                    openProgress(player, quest, state);
                    return;
                }
            }
        }
        player.closeDialog();

        repository.complete(uuid, quest.id(), !quest.rewards().isEmpty(), quest.onComplete())
                .whenComplete((queued, error) -> mainThread.run(() -> {
                    try {
                        Player online = players.find(uuid);
                        if (error != null) {
                            failTurnIn(uuid, quest, online, rollbacks, error);
                            return;
                        }
                        PlayerQuestState current = cache.getOrDefault(uuid, state);
                        current.complete(quest.id(), Instant.now().getEpochSecond());
                        // the flags land before the rewards are chosen, so a reward gated on a
                        // choice this completion records is granted in the same turn-in
                        current.apply(quest.onComplete());
                        events.publish(new QuestCompletedEvent(player, quest, current.timesCompleted(quest.id())));
                        // an offline player keeps the queued rewards; their next join delivers them
                        if (online == null) return;
                        List<Component> summary = deliver(online, queued, quest);
                        online.sendActionBar(MINI.deserialize("<gold>Quest complete: ").append(quest.name()));
                        openRewardSummary(online, quest, summary);
                    } finally {
                        completing.remove(key);
                    }
                }));
    }

    private void failTurnIn(UUID uuid, QuestDefinition quest, @Nullable Player online,
                            List<Consumer<Player>> rollbacks, Throwable error) {
        logger.log(Level.WARNING, "Failed to record completion of quest '" + quest.id() + "' for " + uuid, error);
        if (online == null) {
            if (!rollbacks.isEmpty()) {
                logger.warning("Player " + uuid + " went offline before the failed turn-in of quest '"
                        + quest.id() + "' could be undone; what they handed in was not returned.");
            }
            return;
        }
        rollBack(online, rollbacks);
        online.sendActionBar(MINI.deserialize("<red>Something went wrong completing that quest; try again."));
    }

    /** Undoes what the turn-in hooks consumed. */
    private void rollBack(Player player, List<Consumer<Player>> rollbacks) {
        for (Consumer<Player> rollback : rollbacks) {
            try {
                rollback.accept(player);
            } catch (RuntimeException e) {
                logger.log(Level.WARNING, "Failed to undo a turn-in for " + player.getUniqueId(), e);
            }
        }
    }

    /**
     * Grants queued reward deliveries, clearing each row once its rewards have landed.
     * Delivery is at-least-once: anything that interrupts a delivery leaves the row queued
     * and the next join repeats it, rather than dropping the rewards.
     *
     * @param summarise the quest whose summary lines to return, or null when none is wanted
     * @return the reward lines granted for {@code summarise}, empty if it was not queued
     */
    private List<Component> deliver(Player player, List<PendingReward> queued, @Nullable QuestDefinition summarise) {
        UUID uuid = player.getUniqueId();
        List<Component> summary = List.of();
        for (PendingReward delivery : queued) {
            QuestDefinition quest = config.quests().get(delivery.questId());
            if (quest == null) {
                logger.warning("Dropping rewards queued for unknown quest '" + delivery.questId()
                        + "' owed to " + uuid + ".");
                clearDelivered(uuid, delivery);
                continue;
            }
            RewardService.Granted granted = rewards.grant(player, quest, grantable(player, quest));
            if (summarise != null && quest.id().equals(summarise.id())) summary = granted.summary();
            granted.settled().whenComplete((ignored, error) -> {
                if (error != null) {
                    logger.log(Level.WARNING, "Rewards for quest '" + delivery.questId() + "' did not reach "
                            + uuid + "; they stay queued for their next join.", error);
                    return;
                }
                clearDelivered(uuid, delivery);
            });
        }
        return summary;
    }

    /**
     * Picks the rewards whose gates hold for this player right now. Evaluated at delivery
     * rather than at turn-in, so an immediate delivery and one replayed on a later join
     * read the same flags.
     */
    private List<QuestRewardEntry> grantable(Player player, QuestDefinition quest) {
        PlayerQuestState state = cache.get(player.getUniqueId());
        List<QuestRewardEntry> grantable = new ArrayList<>();
        for (QuestRewardEntry entry : quest.rewards()) {
            if (!entry.isConditional() || (state != null && QuestConditions.test(player, state, entry.condition()))) {
                grantable.add(entry);
            }
        }
        return grantable;
    }

    private void clearDelivered(UUID uuid, PendingReward delivery) {
        logOnFailure(repository.clearPendingReward(uuid, delivery.deliveryId()),
                "clear delivered rewards for quest '" + delivery.questId() + "' for " + uuid);
    }

    /** Hands over rewards owed from a completion the player was not around to collect. */
    private void deliverQueued(UUID uuid) {
        repository.pendingRewards(uuid).whenComplete((queued, error) -> {
            if (error != null) {
                logger.log(Level.WARNING, "Failed to read queued quest rewards for " + uuid, error);
                return;
            }
            if (queued.isEmpty()) return;
            mainThread.run(() -> {
                Player player = players.find(uuid);
                if (player == null) return;
                deliver(player, queued, null);
                player.sendActionBar(MINI.deserialize("<gold>Rewards you were owed have been delivered."));
            });
        });
    }

    private void openRewardSummary(Player player, QuestDefinition quest, List<Component> summary) {
        List<Component> body = new ArrayList<>();
        body.add(MINI.deserialize("<green>Quest complete!"));
        if (!summary.isEmpty()) {
            body.add(Component.empty());
            body.add(MINI.deserialize("<yellow>Rewards:"));
            body.addAll(summary);
        }
        show(player, quest.name(), body,
                List.of(new ScreenButton(MINI.deserialize("<gray>Close"), player::closeDialog)));
    }

    private void show(Player player, Component title, List<Component> body, List<ScreenButton> buttons) {
        screens.show(player, config.style(), title, body, buttons);
    }

    /** Renders one line per objective on this player's path; gated-out objectives are omitted. */
    private List<Component> objectiveLines(Player player, QuestDefinition quest, PlayerQuestState state) {
        List<Component> lines = new ArrayList<>();
        for (QuestObjective objective : activeObjectives(player, quest, state)) {
            lines.add(evaluator.describe(player, objective, state.progress(quest.id(), objective.id())));
        }
        return lines;
    }

    /**
     * Renders the reward preview. Every reward is listed, including ones gated on a choice the
     * player has not made yet; a gated reward carries its author-written label rather than its
     * condition.
     */
    private List<Component> rewardLines(QuestDefinition quest) {
        List<Component> lines = new ArrayList<>();
        for (QuestRewardEntry entry : quest.rewards()) {
            Component line = rewardLine(entry.reward());
            if (entry.label() != null) {
                line = line.append(MINI.deserialize(" <dark_gray>(" + MINI.escapeTags(entry.label()) + ")"));
            }
            lines.add(line);
        }
        return lines;
    }

    private static Component rewardLine(QuestReward reward) {
        return switch (reward) {
            case QuestReward.ItemReward item ->
                    MINI.deserialize("<white>+ " + item.amount() + "x " + MINI.escapeTags(item.itemId()));
            case QuestReward.CurrencyReward currency ->
                    MINI.deserialize("<white>+ " + currency.amount().toPlainString() + " coins");
            case QuestReward.SkillXpReward xp ->
                    MINI.deserialize("<white>+ " + xp.amount() + " " + MINI.escapeTags(xp.skillId()) + " XP");
        };
    }

    private void notifyProgress(Player player, QuestDefinition quest, QuestObjective objective, PlayerQuestState state) {
        player.sendActionBar(quest.name()
                .append(Component.text("  "))
                .append(evaluator.describe(player, objective, state.progress(quest.id(), objective.id()))));
    }

    private boolean isAvailable(Player player, QuestDefinition quest, PlayerQuestState state) {
        return graph.isAvailable(player, quest, state);
    }

    /**
     * Returns true when every objective that applies to this player is met. A gated objective
     * whose condition is false counts as satisfied.
     */
    private boolean allSatisfied(Player player, QuestDefinition quest, PlayerQuestState state) {
        for (QuestObjective objective : quest.objectives()) {
            if (!isObjectiveActive(player, quest, state, objective)) continue;
            if (!evaluator.satisfied(player, objective, state.progress(quest.id(), objective.id()))) return false;
        }
        return true;
    }

    /** @return true if the objective's {@code if} gate holds, or it has none */
    private boolean isObjectiveActive(Player player, QuestDefinition quest,
                                      PlayerQuestState state, QuestObjective objective) {
        String condition = quest.conditionFor(objective.id());
        return condition == null || QuestConditions.test(player, state, condition);
    }

    /** @return the objectives on this player's path, in display order */
    private List<QuestObjective> activeObjectives(Player player, QuestDefinition quest, PlayerQuestState state) {
        List<QuestObjective> active = new ArrayList<>();
        for (QuestObjective objective : quest.objectives()) {
            if (isObjectiveActive(player, quest, state, objective)) active.add(objective);
        }
        return active;
    }

    private @Nullable PlayerQuestState currentState(Player player) {
        return cache.get(player.getUniqueId());
    }

    private void stateUnavailable(Player player) {
        player.closeDialog();
        player.sendActionBar(MINI.deserialize("<gray>Your quest data isn't loaded yet, try again in a moment."));
    }

    private List<Component> defaulted(List<Component> lines, String fallbackMini) {
        return lines.isEmpty() ? List.of(MINI.deserialize(fallbackMini)) : lines;
    }

    private static String acceptedAgo(long startedAtEpochSeconds) {
        long seconds = Math.max(0, Instant.now().getEpochSecond() - startedAtEpochSeconds);
        if (seconds < 60) return "just now";
        long minutes = seconds / 60;
        if (minutes < 60) return minutes + " minute(s) ago";
        long hours = minutes / 60;
        if (hours < 24) return hours + " hour(s) ago";
        long days = hours / 24;
        return days + " day(s) ago";
    }

    private boolean matchesDimension(World world, String dimension) {
        NamespacedKey worldKey = world.getKey();
        if (dimension.indexOf(':') >= 0) {
            NamespacedKey key = NamespacedKey.fromString(dimension);
            if (key != null && key.equals(worldKey)) return true;
        }
        NamespacedKey sylphianKey = safeNamespacedKey("sylphian", dimension);
        if (sylphianKey != null && sylphianKey.equals(worldKey)) return true;
        return world.getName().equalsIgnoreCase(dimension);
    }

    private static @Nullable NamespacedKey safeNamespacedKey(String namespace, String key) {
        try {
            return new NamespacedKey(namespace, key);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
