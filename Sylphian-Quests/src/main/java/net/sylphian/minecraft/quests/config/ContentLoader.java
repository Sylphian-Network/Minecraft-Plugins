package net.sylphian.minecraft.quests.config;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.jspecify.annotations.Nullable;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.logging.Logger;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Loads quest content from the {@code chains/} and {@code templates/} directories
 * into one in-memory configuration for {@link QuestConfig#from}. Each file under
 * {@code chains/} is one quest chain: the file name (without the {@code .yml}) is
 * the questline id, its top-level keys ({@code name}/{@code requires}/{@code steps})
 * are the questline, and its {@code quests} map holds that chain's member quests.
 * A chain file may also carry {@code reward-tables} and {@code flags} local to it;
 * {@code templates/} files hold shared {@code reward-tables} and {@code flags}. A chain
 * file with no {@code steps} is a plain quest bundle (its quests load, but no questline
 * is emitted).
 *
 * <p>The first definition of a duplicated quest, questline, reward-table, or flag id
 * wins; each collision is recorded and logged. Flag declarations merge into one global
 * registry, so a key used by two chains collides rather than being scoped per chain.</p>
 */
public final class ContentLoader {

    private static final String CHAINS_DIR = "chains";
    private static final String TEMPLATES_DIR = "templates";
    private static final Set<String> QUESTLINE_RESERVED = Set.of("quests", "reward-tables", "flags");
    // A '.' is excluded deliberately: ConfigurationSection treats it as a path separator, so an id
    // carrying one is silently split into nested sections and the definition disappears.
    private static final Pattern ID_PATTERN = Pattern.compile("[a-z0-9_-]+");
    // sylphian_quests_active.quest_id and the matching columns on the progress/completion tables
    private static final int MAX_QUEST_ID_LENGTH = 64;
    // sylphian_quests_flags.flag_key
    private static final int MAX_FLAG_KEY_LENGTH = 128;

    private ContentLoader() {
    }

    /** A repeated quest, questline, or reward-table id across files; the first occurrence is kept. */
    public record Duplicate(String kind, String id, String firstFile, String secondFile) {
    }

    /** A definition dropped while merging because its id is unusable. */
    public record Rejection(String kind, String id, String file, String reason) {
    }

    /** The merged configuration plus the duplicate and rejected ids found while merging. */
    public record LoadResult(YamlConfiguration merged, List<Duplicate> duplicates, List<Rejection> rejections) {
    }

    /**
     * Builds the merged configuration.
     *
     * @param base       the plugin's {@code config.yml} (read only for the {@code dialog} style)
     * @param dataFolder the plugin data folder containing the content directories
     * @param logger     the logger for duplicate/IO warnings
     * @return the merged configuration, the duplicate ids, and the ids rejected as unusable
     */
    public static LoadResult merge(FileConfiguration base, File dataFolder, Logger logger) {
        YamlConfiguration merged = new YamlConfiguration();
        List<Duplicate> duplicates = new ArrayList<>();
        List<Rejection> rejections = new ArrayList<>();
        Map<String, String> questSources = new LinkedHashMap<>();
        Map<String, String> questlineSources = new LinkedHashMap<>();
        Map<String, String> rewardTableSources = new LinkedHashMap<>();
        Map<String, String> flagSources = new LinkedHashMap<>();

        if (base.isConfigurationSection("dialog")) {
            copySection(base.getConfigurationSection("dialog"), merged.createSection("dialog"));
        }

        ConfigurationSection questsOut = merged.createSection("quests");
        ConfigurationSection questlinesOut = merged.createSection("questlines");
        ConfigurationSection flagsOut = merged.createSection("flags");
        Sources sources = new Sources(questSources, questlineSources, rewardTableSources, flagSources);
        Findings findings = new Findings(duplicates, rejections, logger);

        for (File file : ymlFiles(new File(dataFolder, CHAINS_DIR), logger)) {
            YamlConfiguration source = loadWithLiteralKeys(file, logger);
            String fileName = dataFolder.toPath().relativize(file.toPath()).toString();
            String id = stripExtension(file.getName());
            loadChain(source, id, fileName, questlinesOut, questsOut, flagsOut, merged, sources, findings);
        }

        for (File file : ymlFiles(new File(dataFolder, TEMPLATES_DIR), logger)) {
            YamlConfiguration source = loadWithLiteralKeys(file, logger);
            String fileName = dataFolder.toPath().relativize(file.toPath()).toString();
            mergeRewardTables(source, fileName, merged, sources.rewardTables(), findings);
            mergeFlags(source, fileName, flagsOut, sources.flags(), findings);
        }

        return new LoadResult(merged, duplicates, rejections);
    }

    /** Collects what merging found: the duplicates, the rejections, and where to log them. */
    private record Findings(List<Duplicate> duplicates, List<Rejection> rejections, Logger logger) {

        void duplicate(String kind, String id, String firstFile, String secondFile) {
            duplicates.add(new Duplicate(kind, id, firstFile, secondFile));
            logger.warning("Duplicate " + kind + " id '" + id + "' in " + secondFile
                    + " (already defined in " + firstFile + "); keeping the first.");
        }

        void reject(String kind, String id, String file, String reason) {
            rejections.add(new Rejection(kind, id, file, reason));
            logger.warning("Skipping " + kind + " '" + id + "' in " + file + ": " + reason);
        }
    }

    /**
     * Checks an id is usable as both a configuration key and a database value.
     *
     * @param id        the id to check
     * @param maxLength the storage limit, or 0 when the id is never persisted
     * @param column    the column enforcing {@code maxLength}, for the message
     * @return null if the id is fine, otherwise the reason to reject it
     */
    private static @Nullable String rejectReason(String id, int maxLength, @Nullable String column) {
        if (!ID_PATTERN.matcher(id).matches()) {
            return id.indexOf('.') >= 0
                    ? "ids may not contain '.' (it is a config path separator, which splits the definition apart); "
                            + "allowed characters are a-z, 0-9, '_' and '-'"
                    : "invalid id (allowed characters are a-z, 0-9, '_' and '-')";
        }
        if (maxLength > 0 && id.length() > maxLength) {
            return "id is " + id.length() + " characters; " + column + " holds "
                    + maxLength + ", so nothing could be saved against it";
        }
        return null;
    }

    private record Sources(
            Map<String, String> quests, Map<String, String> questlines,
            Map<String, String> rewardTables, Map<String, String> flags) {
    }

    private static void loadChain(
            ConfigurationSection source, String id, String fileName,
            ConfigurationSection questlinesOut, ConfigurationSection questsOut,
            ConfigurationSection flagsOut, YamlConfiguration merged,
            Sources sources, Findings findings) {

        if (source.isSet("steps")) {
            String reason = rejectReason(id, 0, null);
            String prior = sources.questlines().get(id);
            if (reason != null) {
                findings.reject("questline", id, fileName, "the file name resolves to an unusable id: " + reason);
            } else if (prior != null) {
                findings.duplicate("questline", id, prior, fileName);
            } else {
                sources.questlines().put(id, fileName);
                copyQuestlineFields(source, questlinesOut.createSection(id));
            }
        }

        mergeQuests(source, fileName, questsOut, sources.quests(), findings);
        mergeRewardTables(source, fileName, merged, sources.rewardTables(), findings);
        mergeFlags(source, fileName, flagsOut, sources.flags(), findings);
    }

    private static void mergeFlags(
            ConfigurationSection source, String fileName, ConfigurationSection target,
            Map<String, String> seen, Findings findings) {
        ConfigurationSection section = source.getConfigurationSection("flags");
        if (section == null) return;
        for (String key : section.getKeys(false)) {
            String reason = rejectReason(key, MAX_FLAG_KEY_LENGTH, "sylphian_quests_flags.flag_key");
            if (reason != null) {
                findings.reject("flag", key, fileName, reason);
                continue;
            }
            ConfigurationSection entry = section.getConfigurationSection(key);
            if (entry == null) {
                findings.reject("flag", key, fileName, "declaration is not a section");
                continue;
            }
            String prior = seen.get(key);
            if (prior != null) {
                findings.duplicate("flag", key, prior, fileName);
                continue;
            }
            seen.put(key, fileName);
            copySection(entry, target.createSection(key));
        }
    }

    private static void copyQuestlineFields(ConfigurationSection source, ConfigurationSection target) {
        for (String key : source.getKeys(false)) {
            if (QUESTLINE_RESERVED.contains(key)) continue;
            Object value = source.get(key);
            if (value instanceof ConfigurationSection child) {
                copySection(child, target.createSection(key));
            } else {
                target.set(key, value);
            }
        }
    }

    private static void mergeQuests(
            ConfigurationSection source, String fileName, ConfigurationSection target,
            Map<String, String> seen, Findings findings) {
        ConfigurationSection section = source.getConfigurationSection("quests");
        if (section == null) return;
        for (String id : section.getKeys(false)) {
            // judge the id before any lookup: reading it back would path-split a bad one
            String reason = rejectReason(id, MAX_QUEST_ID_LENGTH, "sylphian_quests_active.quest_id");
            if (reason != null) {
                findings.reject("quest", id, fileName, reason);
                continue;
            }
            ConfigurationSection entry = section.getConfigurationSection(id);
            if (entry == null) continue;
            String prior = seen.get(id);
            if (prior != null) {
                findings.duplicate("quest", id, prior, fileName);
                continue;
            }
            seen.put(id, fileName);
            copySection(entry, target.createSection(id));
        }
    }

    private static void mergeRewardTables(
            ConfigurationSection source, String fileName, YamlConfiguration merged,
            Map<String, String> seen, Findings findings) {
        ConfigurationSection section = source.getConfigurationSection("reward-tables");
        if (section == null) return;
        for (String id : section.getKeys(false)) {
            String reason = rejectReason(id, 0, null);
            if (reason != null) {
                findings.reject("reward-table", id, fileName, reason);
                continue;
            }
            String prior = seen.get(id);
            if (prior != null) {
                findings.duplicate("reward-table", id, prior, fileName);
                continue;
            }
            seen.put(id, fileName);
            merged.set("reward-tables." + id, section.getList(id));
        }
    }

    private static void copySection(ConfigurationSection from, ConfigurationSection to) {
        for (String key : from.getKeys(false)) {
            Object value = from.get(key);
            if (value instanceof ConfigurationSection child) {
                copySection(child, to.createSection(key));
            } else {
                to.set(key, value);
            }
        }
    }

    /**
     * Reads a content file keeping every YAML key literal, so an id containing the default
     * {@code '.'} path separator reaches {@link #rejectReason} intact instead of arriving
     * already split into nested sections.
     */
    private static YamlConfiguration loadWithLiteralKeys(File file, Logger logger) {
        YamlConfiguration config = new YamlConfiguration();
        // a separator that cannot occur in a key
        config.options().pathSeparator('\0');
        try {
            config.load(file);
        } catch (IOException | InvalidConfigurationException e) {
            logger.warning("Failed to read " + file.getName() + ": " + e.getMessage());
        }
        return config;
    }

    private static String stripExtension(String name) {
        int dot = name.lastIndexOf('.');
        return dot < 0 ? name : name.substring(0, dot);
    }

    private static List<File> ymlFiles(File dir, Logger logger) {
        if (!dir.isDirectory()) return List.of();
        try (Stream<Path> stream = Files.walk(dir.toPath())) {
            return stream.filter(Files::isRegularFile)
                    .filter(p -> p.toString().toLowerCase(Locale.ROOT).endsWith(".yml"))
                    .sorted()
                    .map(Path::toFile)
                    .toList();
        } catch (IOException e) {
            logger.warning("Failed to read content directory " + dir + ": " + e.getMessage());
            return List.of();
        }
    }
}
