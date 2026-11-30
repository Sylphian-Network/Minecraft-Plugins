package net.sylphian.minecraft.quests.service;

import net.sylphian.minecraft.quests.config.QuestConfig;
import net.sylphian.minecraft.quests.config.QuestDefinition;
import net.sylphian.minecraft.quests.config.QuestlineDefinition;
import net.sylphian.minecraft.quests.config.QuestlineStep;
import net.sylphian.minecraft.quests.config.StepBranch;
import org.bukkit.entity.Player;
import org.jspecify.annotations.Nullable;

import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Availability brain for quests. Precomputes questline membership, in-line
 * predecessors, and questline-level prerequisites, then answers whether a quest is
 * currently offerable to a player. A quest is available when it is not active, its
 * explicit {@code requires} and its questline predecessors are completed, every
 * questline its line requires is fully completed, and it is either not yet completed
 * or repeatable with its cooldown elapsed.
 */
public final class QuestGraph {

    /** An incoming edge into a step: the predecessor quest and the condition gating the edge. */
    private record Edge(String from, @Nullable String condition) {
    }

    private final QuestConfig config;
    private final Map<String, String> questlineOf = new HashMap<>();
    private final Map<String, List<Edge>> predecessors = new HashMap<>();
    private final Map<String, List<String>> questlineRequires = new HashMap<>();
    private final Map<String, List<String>> questlineSteps = new HashMap<>();

    public QuestGraph(QuestConfig config) {
        this.config = config;
        build();
    }

    private void build() {
        for (QuestlineDefinition line : config.questlines().values()) {
            questlineSteps.put(line.id(), new ArrayList<>(line.steps().keySet()));
            questlineRequires.put(line.id(), line.requires());
            for (String questId : line.steps().keySet()) {
                questlineOf.putIfAbsent(questId, line.id());
            }
            for (QuestlineStep step : line.steps().values()) {
                for (StepBranch branch : step.next()) {
                    predecessors.computeIfAbsent(branch.to(), k -> new ArrayList<>())
                            .add(new Edge(step.questId(), branch.condition()));
                }
            }
        }
    }

    /**
     * @param player the player the quest would be offered to, for permission and inventory
     *               conditions; null where no player is in scope
     * @param quest  the quest to test
     * @param state  the player's quest state
     * @return true if the quest can currently be offered to the player
     */
    public boolean isAvailable(@Nullable Player player, QuestDefinition quest, PlayerQuestState state) {
        if (state.isActive(quest.id())) return false;

        for (String required : quest.requires()) {
            if (isCondition(required)) {
                if (!QuestConditions.test(player, state, required)) return false;
            } else if (!state.isCompleted(required)) {
                return false;
            }
        }
        List<Edge> edges = predecessors.getOrDefault(quest.id(), List.of());
        if (!edges.isEmpty() && !anyEdgeOpen(player, edges, state)) return false;
        String lineId = questlineOf.get(quest.id());
        if (lineId != null) {
            for (String requiredLine : questlineRequires.getOrDefault(lineId, List.of())) {
                if (!isQuestlineComplete(requiredLine, state)) return false;
            }
        }

        if (state.isCompleted(quest.id())) {
            if (!quest.repeatable()) return false;
            return !(quest.cooldownSeconds() > 0
                    && Instant.now().getEpochSecond() - state.completedAt(quest.id()) < quest.cooldownSeconds());
        }
        return true;
    }

    /** @return true if at least one incoming edge is open: its predecessor completed and its condition holds */
    private boolean anyEdgeOpen(@Nullable Player player, List<Edge> edges, PlayerQuestState state) {
        for (Edge edge : edges) {
            if (state.isCompleted(edge.from()) && QuestConditions.test(player, state, edge.condition())) {
                return true;
            }
        }
        return false;
    }

    /**
     * A {@code requires} entry is a condition expression rather than a quest id when it contains
     * a colon. Unambiguous because a quest id can only hold {@code [a-z0-9_-]}.
     */
    private static boolean isCondition(String entry) {
        return entry.indexOf(':') >= 0;
    }

    /**
     * @param questlineId the questline id
     * @param state       the player's quest state
     * @return true if every step of the questline is completed (false for an unknown or empty line)
     */
    public boolean isQuestlineComplete(String questlineId, PlayerQuestState state) {
        List<String> steps = questlineSteps.get(questlineId);
        if (steps == null || steps.isEmpty()) return false;
        for (String questId : steps) {
            if (!state.isCompleted(questId)) return false;
        }
        return true;
    }

    /**
     * Returns the quest ids that must be completed before {@code questId} becomes available.
     *
     * <p>A {@code requires} entry that is a condition contributes only the quests it names through
     * {@code quest-complete}; flag reads are not dependencies, so a deadlock mediated purely by
     * flags is outside what cycle detection sees.</p>
     *
     * @param questId the quest to inspect
     * @return the quest ids it depends on
     */
    public Set<String> dependenciesOf(String questId) {
        Set<String> deps = new LinkedHashSet<>();
        QuestDefinition quest = config.quests().get(questId);
        if (quest != null) {
            for (String required : quest.requires()) {
                if (isCondition(required)) {
                    deps.addAll(QuestConditions.completionDependencies(required));
                } else {
                    deps.add(required);
                }
            }
        }
        for (Edge edge : predecessors.getOrDefault(questId, List.of())) {
            deps.add(edge.from());
        }
        String lineId = questlineOf.get(questId);
        if (lineId != null) {
            for (String requiredLine : questlineRequires.getOrDefault(lineId, List.of())) {
                deps.addAll(questlineSteps.getOrDefault(requiredLine, List.of()));
            }
        }
        return deps;
    }

    /**
     * Finds dependency cycles across quests and questlines.
     *
     * @return one {@code "a -> b -> a"} path string per distinct cycle, empty if the graph is acyclic
     */
    public List<String> detectCycles() {
        Set<String> nodes = new LinkedHashSet<>(config.quests().keySet());
        for (List<String> steps : questlineSteps.values()) {
            nodes.addAll(steps);
        }
        List<String> cycles = new ArrayList<>();
        Set<String> signatures = new HashSet<>();
        Set<String> visited = new HashSet<>();
        Set<String> onStack = new HashSet<>();
        Deque<String> path = new ArrayDeque<>();
        for (String node : nodes) {
            if (!visited.contains(node)) {
                dfs(node, visited, onStack, path, cycles, signatures);
            }
        }
        return cycles;
    }

    private void dfs(String node, Set<String> visited, Set<String> onStack,
                     Deque<String> path, List<String> cycles, Set<String> signatures) {
        visited.add(node);
        onStack.add(node);
        path.addLast(node);
        for (String dep : dependenciesOf(node)) {
            if (onStack.contains(dep)) {
                recordCycle(dep, path, cycles, signatures);
            } else if (!visited.contains(dep)) {
                dfs(dep, visited, onStack, path, cycles, signatures);
            }
        }
        path.removeLast();
        onStack.remove(node);
    }

    private void recordCycle(String start, Deque<String> path, List<String> cycles, Set<String> signatures) {
        List<String> cycle = new ArrayList<>();
        boolean capture = false;
        for (String node : path) {
            if (node.equals(start)) capture = true;
            if (capture) cycle.add(node);
        }
        cycle.add(start);
        String signature = new java.util.TreeSet<>(cycle).toString();
        if (signatures.add(signature)) {
            cycles.add(String.join(" -> ", cycle));
        }
    }
}
