package net.sylphian.minecraft.quests.config;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.sylphian.minecraft.quests.api.ObjectiveContext;
import net.sylphian.minecraft.quests.api.ObjectiveType;
import net.sylphian.minecraft.quests.api.QuestObjective;
import net.sylphian.minecraft.quests.api.QuestObjectiveRegistry;
import net.sylphian.minecraft.quests.dialogue.DialogStyle;
import net.sylphian.minecraft.quests.objective.UnresolvedObjective;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.jspecify.annotations.Nullable;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.logging.Logger;

/**
 * Immutable holder for all quest definitions. Rebuilt on reload and swapped by
 * reference. Parsing is lenient: an invalid quest, objective, reward, or questline
 * is skipped and logged rather than aborting the load.
 *
 * @param quests       quest definitions keyed by id
 * @param questlines   questline definitions keyed by id
 * @param rewardTables named reusable reward lists keyed by id
 * @param flags        the declared story flag registry keyed by flag key
 * @param style        shared styling for the quest dialog screens
 */
public record QuestConfig(
        Map<String, QuestDefinition> quests,
        Map<String, QuestlineDefinition> questlines,
        Map<String, List<QuestReward>> rewardTables,
        Map<String, FlagDefinition> flags,
        DialogStyle style) {

    private static final MiniMessage MINI = MiniMessage.miniMessage();
    // sylphian_quests_progress.objective_id
    private static final int MAX_OBJECTIVE_ID_LENGTH = 128;

    /** No content at all, held until the first content build completes. */
    public static final QuestConfig EMPTY =
            new QuestConfig(Map.of(), Map.of(), Map.of(), Map.of(), DialogStyle.DEFAULT);

    /**
     * Parses the whole quest config.
     *
     * @param config the file configuration to read
     * @param logger the logger for warnings
     * @return the parsed, immutable holder
     */
    public static QuestConfig from(FileConfiguration config, Logger logger) {
        DialogStyle style = parseStyle(config.getConfigurationSection("dialog"));
        Map<String, QuestlineDefinition> questlines =
                parseQuestlines(config.getConfigurationSection("questlines"), logger);
        Map<String, List<QuestReward>> rewardTables =
                parseRewardTables(config.getConfigurationSection("reward-tables"), logger);
        Map<String, FlagDefinition> flags =
                parseFlags(config.getConfigurationSection("flags"), logger);
        Map<String, QuestDefinition> quests = new LinkedHashMap<>();
        ConfigurationSection section = config.getConfigurationSection("quests");
        if (section == null) {
            logger.warning("No 'quests' section found; no quests will be defined.");
            return new QuestConfig(Collections.unmodifiableMap(quests),
                    Collections.unmodifiableMap(questlines),
                    Collections.unmodifiableMap(rewardTables),
                    Collections.unmodifiableMap(flags), style);
        }

        for (String id : section.getKeys(false)) {
            ConfigurationSection quest = section.getConfigurationSection(id);
            if (quest == null) {
                logger.warning("Quest '" + id + "' is not a section; skipping.");
                continue;
            }
            QuestDefinition definition = parseQuest(id, quest, rewardTables, logger);
            if (definition != null) {
                quests.put(id, definition);
            }
        }
        return new QuestConfig(Collections.unmodifiableMap(quests),
                Collections.unmodifiableMap(questlines),
                Collections.unmodifiableMap(rewardTables),
                Collections.unmodifiableMap(flags), style);
    }

    private static Map<String, FlagDefinition> parseFlags(
            @Nullable ConfigurationSection section, Logger logger) {
        Map<String, FlagDefinition> flags = new LinkedHashMap<>();
        if (section == null) return flags;
        for (String key : section.getKeys(false)) {
            ConfigurationSection entry = section.getConfigurationSection(key);
            if (entry == null) {
                logger.warning("Flag '" + key + "' is not a section; skipping.");
                continue;
            }
            FlagDefinition.Type type = FlagDefinition.Type.parse(entry.getString("type", "choice"));
            if (type == null) {
                logger.warning("Flag '" + key + "' has an unknown 'type' '" + entry.getString("type")
                        + "'; expected choice, boolean or number. Skipping.");
                continue;
            }
            FlagDefinition.Writer writer = FlagDefinition.Writer.parse(entry.getString("written-by", "either"));
            if (writer == null) {
                logger.warning("Flag '" + key + "' has an unknown 'written-by' '" + entry.getString("written-by")
                        + "'; expected quest, npc or either. Skipping.");
                continue;
            }
            List<String> values = List.copyOf(entry.getStringList("values"));
            if (type == FlagDefinition.Type.CHOICE && values.isEmpty()) {
                logger.warning("Flag '" + key + "' is a choice flag with no 'values'; skipping.");
                continue;
            }
            flags.put(key, new FlagDefinition(key, type, values, writer, entry.getString("description", "")));
        }
        return flags;
    }

    private static Map<String, List<QuestReward>> parseRewardTables(
            @Nullable ConfigurationSection section, Logger logger) {
        Map<String, List<QuestReward>> tables = new LinkedHashMap<>();
        if (section == null) return tables;
        for (String id : section.getKeys(false)) {
            List<QuestReward> rewards = parseRewards(
                    section.getMapList(id), "reward-table '" + id + "'", Map.of(), logger);
            tables.put(id, rewards);
        }
        return tables;
    }

    private static Map<String, QuestlineDefinition> parseQuestlines(
            @Nullable ConfigurationSection section, Logger logger) {
        Map<String, QuestlineDefinition> questlines = new LinkedHashMap<>();
        if (section == null) return questlines;
        for (String id : section.getKeys(false)) {
            ConfigurationSection line = section.getConfigurationSection(id);
            if (line == null) {
                logger.warning("Questline '" + id + "' is not a section; skipping.");
                continue;
            }
            QuestlineDefinition definition = parseQuestline(id, line, logger);
            if (definition != null) {
                questlines.put(id, definition);
            }
        }
        return questlines;
    }

    private static @Nullable QuestlineDefinition parseQuestline(
            String id, ConfigurationSection line, Logger logger) {
        LinkedHashMap<String, QuestlineStep> steps = parseSteps(id, line, logger);
        if (steps.isEmpty()) {
            logger.warning("Questline '" + id + "' has no valid steps; skipping.");
            return null;
        }
        Component name = MINI.deserialize(line.getString("name", id));
        List<String> requires = List.copyOf(line.getStringList("requires"));
        return new QuestlineDefinition(id, name, requires, steps);
    }

    private static LinkedHashMap<String, QuestlineStep> parseSteps(
            String questlineId, ConfigurationSection line, Logger logger) {
        LinkedHashMap<String, QuestlineStep> steps = new LinkedHashMap<>();
        if (line.isList("steps")) {
            List<String> ids = new ArrayList<>();
            for (Object raw : line.getList("steps", List.of())) {
                if (raw != null) ids.add(raw.toString());
            }
            for (int i = 0; i < ids.size(); i++) {
                String questId = ids.get(i);
                List<StepBranch> next = i + 1 < ids.size()
                        ? List.of(new StepBranch(ids.get(i + 1), null)) : List.of();
                if (steps.putIfAbsent(questId, new QuestlineStep(questId, next)) != null) {
                    logger.warning("Questline '" + questlineId + "' lists quest '" + questId
                            + "' more than once; keeping the first.");
                }
            }
        } else if (line.isConfigurationSection("steps")) {
            ConfigurationSection stepsSection = line.getConfigurationSection("steps");
            for (String questId : stepsSection.getKeys(false)) {
                ConfigurationSection step = stepsSection.getConfigurationSection(questId);
                steps.put(questId, new QuestlineStep(questId, parseBranches(step)));
            }
        } else if (line.isSet("steps")) {
            logger.warning("Questline '" + questlineId + "' has a 'steps' that is neither a list nor a map; skipping.");
        }
        return steps;
    }

    private static List<StepBranch> parseBranches(@Nullable ConfigurationSection step) {
        if (step == null) return List.of();
        List<StepBranch> branches = new ArrayList<>();
        for (Object raw : step.getList("next", List.of())) {
            if (raw instanceof Map<?, ?> map) {
                String to = asString(map.get("to"));
                if (to != null) {
                    branches.add(new StepBranch(to.trim(), asString(map.get("if"))));
                }
            } else if (raw != null) {
                branches.add(new StepBranch(raw.toString(), null));
            }
        }
        return Collections.unmodifiableList(branches);
    }

    private static DialogStyle parseStyle(@Nullable ConfigurationSection section) {
        if (section == null) return DialogStyle.DEFAULT;
        int columns = Math.max(1, section.getInt("columns", 1));
        int buttonWidth = Math.max(0, section.getInt("button-width", 0));
        boolean closeWithEscape = section.getBoolean("close-with-escape", true);
        return new DialogStyle(columns, buttonWidth, closeWithEscape);
    }

    /** @return quests offered by the given npc id, in config order */
    public List<QuestDefinition> forGiver(String npcId) {
        List<QuestDefinition> result = new ArrayList<>();
        for (QuestDefinition quest : quests.values()) {
            if (quest.giverNpc().equals(npcId)) {
                result.add(quest);
            }
        }
        return result;
    }

    /** @return every distinct giver npc id referenced by a quest */
    public java.util.Set<String> giverNpcIds() {
        java.util.Set<String> givers = new java.util.LinkedHashSet<>();
        for (QuestDefinition quest : quests.values()) {
            givers.add(quest.giverNpc());
        }
        return givers;
    }

    private static @Nullable QuestDefinition parseQuest(
            String id, ConfigurationSection quest, Map<String, List<QuestReward>> rewardTables, Logger logger) {
        String giver = quest.getString("giver-npc");
        if (giver == null || giver.isBlank()) {
            logger.warning("Quest '" + id + "' has no 'giver-npc'; skipping.");
            return null;
        }

        Map<String, String> objectiveConditions = new LinkedHashMap<>();
        List<QuestObjective> objectives =
                parseObjectives(quest.getMapList("objectives"), id, objectiveConditions, logger);
        if (objectives.isEmpty()) {
            logger.warning("Quest '" + id + "' has no valid objectives; skipping.");
            return null;
        }

        Component name = MINI.deserialize(quest.getString("name", id));
        Component description = MINI.deserialize(quest.getString("description", ""));
        List<String> requires = quest.getStringList("requires");
        boolean repeatable = quest.getBoolean("repeatable", false);
        long cooldownSeconds = quest.getLong("cooldown-seconds", 0L);
        List<QuestRewardEntry> rewards =
                parseRewardEntries(quest.getMapList("rewards"), "Quest '" + id + "'", rewardTables, logger);
        QuestDialogueText dialogue = parseDialogue(quest.getConfigurationSection("dialogue"));
        FlagEffects onAccept = parseFlagEffects(quest, "accept", id, logger);
        FlagEffects onComplete = parseFlagEffects(quest, "complete", id, logger);

        return new QuestDefinition(id, name, description, giver.trim(),
                List.copyOf(requires), repeatable, cooldownSeconds,
                objectives, Collections.unmodifiableMap(objectiveConditions),
                rewards, dialogue, onAccept, onComplete);
    }

    /**
     * Reads the {@code set-/clear-/add-flags-on-<when>} trio for one lifecycle point.
     *
     * @param when either {@code "accept"} or {@code "complete"}
     */
    private static FlagEffects parseFlagEffects(
            ConfigurationSection quest, String when, String questId, Logger logger) {
        Map<String, String> set = new LinkedHashMap<>();
        ConfigurationSection setSection = quest.getConfigurationSection("set-flags-on-" + when);
        if (setSection != null) {
            for (String key : setSection.getKeys(false)) {
                Object value = setSection.get(key);
                if (value != null) set.put(key, value.toString());
            }
        }

        List<String> clear = List.copyOf(quest.getStringList("clear-flags-on-" + when));

        Map<String, Long> add = new LinkedHashMap<>();
        ConfigurationSection addSection = quest.getConfigurationSection("add-flags-on-" + when);
        if (addSection != null) {
            for (String key : addSection.getKeys(false)) {
                Object value = addSection.get(key);
                if (value instanceof Number number) {
                    add.put(key, number.longValue());
                } else {
                    logger.warning("Quest '" + questId + "' has a non-numeric 'add-flags-on-" + when
                            + "' delta for flag '" + key + "'; skipping it.");
                }
            }
        }

        if (set.isEmpty() && clear.isEmpty() && add.isEmpty()) return FlagEffects.NONE;
        return new FlagEffects(Collections.unmodifiableMap(set), clear, Collections.unmodifiableMap(add));
    }

    /**
     * Parses the objective list, collecting any {@code if:} gates into {@code conditions}
     * keyed by objective id rather than storing them on the objectives themselves.
     */
    private static List<QuestObjective> parseObjectives(
            List<Map<?, ?>> raw, String questId, Map<String, String> conditions, Logger logger) {
        List<QuestObjective> objectives = new ArrayList<>();
        java.util.Set<String> usedIds = new java.util.HashSet<>();
        for (int index = 0; index < raw.size(); index++) {
            Map<?, ?> entry = raw.get(index);
            QuestObjective objective = parseObjective(entry, questId, index, usedIds, logger);
            if (objective == null) continue;
            objectives.add(objective);
            String condition = asString(entry.get("if"));
            if (condition != null && !condition.isBlank()) {
                conditions.put(objective.id(), condition.trim());
            }
        }
        return Collections.unmodifiableList(objectives);
    }

    private static @Nullable QuestObjective parseObjective(
            Map<?, ?> entry, String questId, int index, java.util.Set<String> usedIds, Logger logger) {
        String type = asString(entry.get("type"));
        if (type == null) {
            logger.warning("Quest '" + questId + "' has an objective with no 'type'; skipping it.");
            return null;
        }
        String typeId = type.toLowerCase(Locale.ROOT);
        String explicitId = asString(entry.get("id"));
        ObjectiveContext ctx = new ObjectiveContext(entry, questId, explicitId, logger);

        ObjectiveType objectiveType = QuestObjectiveRegistry.get(typeId).orElse(null);
        QuestObjective objective;
        if (objectiveType == null) {
            // parsing runs before contributing plugins have registered their kinds, so an unknown
            // type is provisional here; QuestContentValidator reports whatever is still unresolved
            // once every plugin has enabled
            objective = new UnresolvedObjective(
                    explicitId != null ? explicitId.trim() : typeId + ":" + index, typeId);
        } else {
            objective = objectiveType.parse(ctx);
            if (objective == null) return null;
        }

        if (objective.id().length() > MAX_OBJECTIVE_ID_LENGTH) {
            logger.warning("Quest '" + questId + "' has an objective whose id '" + objective.id() + "' is "
                    + objective.id().length() + " characters; the database column holds "
                    + MAX_OBJECTIVE_ID_LENGTH + ", so no progress could be saved against it. Skipping it.");
            return null;
        }
        if (!usedIds.add(objective.id())) {
            logger.warning("Quest '" + questId + "' has two objectives that both resolve to id '" + objective.id()
                    + "'; give one an explicit 'id' to disambiguate. Skipping the duplicate.");
            return null;
        }
        return objective;
    }

    /**
     * Parses a quest's reward list, carrying each entry's {@code if} / {@code if-label} gate.
     *
     * <p>A {@code table} reference expands to its rewards; the referencing entry's condition and
     * label apply to every reward the table contributes, so a whole table can be gated at once.</p>
     */
    private static List<QuestRewardEntry> parseRewardEntries(
            List<Map<?, ?>> raw, String where, Map<String, List<QuestReward>> tables, Logger logger) {
        List<QuestRewardEntry> entries = new ArrayList<>();
        for (Map<?, ?> entry : raw) {
            String condition = trimmedOrNull(asString(entry.get("if")));
            String label = trimmedOrNull(asString(entry.get("if-label")));
            for (QuestReward reward : parseRewards(List.of(entry), where, tables, logger)) {
                entries.add(new QuestRewardEntry(reward, condition, label));
            }
        }
        return Collections.unmodifiableList(entries);
    }

    private static @Nullable String trimmedOrNull(@Nullable String value) {
        if (value == null) return null;
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static List<QuestReward> parseRewards(
            List<Map<?, ?>> raw, String where, Map<String, List<QuestReward>> tables, Logger logger) {
        List<QuestReward> rewards = new ArrayList<>();
        for (Map<?, ?> entry : raw) {
            String table = asString(entry.get("table"));
            if (table != null) {
                List<QuestReward> resolved = tables.get(table.trim());
                if (resolved == null) {
                    logger.warning(where + " references unknown reward-table '" + table + "'; skipping it.");
                } else {
                    rewards.addAll(resolved);
                }
                continue;
            }
            String type = asString(entry.get("type"));
            if (type == null) {
                logger.warning(where + " has a reward with no 'type'; skipping it.");
                continue;
            }
            QuestReward reward = switch (type.toLowerCase(Locale.ROOT)) {
                case "item" -> {
                    String item = asString(entry.get("id"));
                    int amount = asInt(entry.get("amount"), 1);
                    yield item == null ? null : new QuestReward.ItemReward(item.trim(), Math.max(1, amount));
                }
                case "currency" -> {
                    BigDecimal amount = asDecimal(entry.get("amount"));
                    yield (amount == null || amount.signum() <= 0)
                            ? null : new QuestReward.CurrencyReward(amount);
                }
                case "skill-xp" -> {
                    String skill = asString(entry.get("skill"));
                    long amount = (long) asDouble(entry.get("amount"), 0);
                    yield (skill == null || amount <= 0) ? null : new QuestReward.SkillXpReward(skill.trim(), amount);
                }
                default -> null;
            };
            if (reward == null) {
                logger.warning(where + " has an invalid '" + type + "' reward; skipping it.");
            } else {
                rewards.add(reward);
            }
        }
        return Collections.unmodifiableList(rewards);
    }

    private static QuestDialogueText parseDialogue(@Nullable ConfigurationSection section) {
        if (section == null) {
            return new QuestDialogueText(List.of(), List.of(), List.of());
        }
        return new QuestDialogueText(
                lines(section.getStringList("offer")),
                lines(section.getStringList("progress")),
                lines(section.getStringList("turnin")));
    }

    private static List<Component> lines(List<String> raw) {
        List<Component> lines = new ArrayList<>();
        for (String line : raw) {
            lines.add(MINI.deserialize(line));
        }
        return Collections.unmodifiableList(lines);
    }

    private static @Nullable String asString(@Nullable Object value) {
        return value == null ? null : value.toString();
    }

    private static int asInt(@Nullable Object value, int fallback) {
        return value instanceof Number number ? number.intValue() : fallback;
    }

    private static double asDouble(@Nullable Object value, double fallback) {
        return value instanceof Number number ? number.doubleValue() : fallback;
    }

    /**
     * Reads a monetary amount, normalised so equal amounts compare equal and render
     * without a trailing zero.
     *
     * @param value the raw config value
     * @return the amount, or null if it is absent or not a number
     */
    private static @Nullable BigDecimal asDecimal(@Nullable Object value) {
        if (!(value instanceof Number number)) return null;
        // via toString so a double keeps its shortest round-trip form, not its binary expansion
        BigDecimal stripped = new BigDecimal(number.toString()).stripTrailingZeros();
        return stripped.scale() < 0 ? stripped.setScale(0) : stripped;
    }
}
