package net.sylphian.minecraft.npcs.config;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;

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
import java.util.stream.Stream;

/**
 * Loads NPC content from the {@code npcs/} directory, one file per NPC, into one
 * in-memory configuration for {@link NpcConfig#from}. A file's name (without the
 * {@code .yml}) is the NPC id and its top-level keys are that NPC's fields; its
 * {@code dialogues} are re-keyed per NPC as {@code <npcId>:<dialogueId>} and its
 * {@code placements} are tagged with the NPC id. Any file may contribute shared
 * {@code snippets}; a file with no {@code type} (e.g. {@code _shared.yml}) is read
 * for snippets only.
 *
 * <p>The first definition of a duplicated npc, dialogue, or snippet id wins; each
 * collision is recorded and logged.</p>
 */
public final class ContentLoader {

    private static final String CONTENT_DIR = "npcs";
    private static final Set<String> NPC_RESERVED = Set.of("placements", "dialogues", "snippets");
    private static final String ID_PATTERN = "[a-z0-9._-]+";

    private ContentLoader() {
    }

    /** A repeated npc, dialogue, or snippet id across files; the first occurrence is kept. */
    public record Duplicate(String kind, String id, String firstFile, String secondFile) {
    }

    /** The merged configuration plus any duplicate ids found while merging. */
    public record LoadResult(YamlConfiguration merged, List<Duplicate> duplicates) {
    }

    /**
     * Builds the merged configuration.
     *
     * @param base       the plugin's {@code config.yml} (read only for settings)
     * @param dataFolder the plugin data folder containing the {@code npcs/} directory
     * @param logger     the logger for duplicate/IO warnings
     * @return the merged configuration and the list of duplicate ids
     */
    public static LoadResult merge(FileConfiguration base, File dataFolder, Logger logger) {
        YamlConfiguration merged = new YamlConfiguration();
        List<Duplicate> duplicates = new ArrayList<>();
        Map<String, String> npcSources = new LinkedHashMap<>();
        Map<String, String> dialogueSources = new LinkedHashMap<>();
        Map<String, String> snippetSources = new LinkedHashMap<>();
        List<Object> placements = new ArrayList<>();

        copyIfSet(base, merged, "view-range");
        copyIfSet(base, merged, "eye-height");

        ConfigurationSection npcsOut = merged.createSection("npcs");
        ConfigurationSection dialoguesOut = merged.createSection("dialogues");
        ConfigurationSection snippetsOut = merged.createSection("snippets");

        File contentDir = new File(dataFolder, CONTENT_DIR);
        for (File file : ymlFiles(contentDir, logger)) {
            YamlConfiguration source = YamlConfiguration.loadConfiguration(file);
            String fileName = dataFolder.toPath().relativize(file.toPath()).toString();
            String id = stripExtension(file.getName());

            mergeSnippets(source, fileName, snippetsOut, snippetSources, duplicates, logger);

            if (!source.isSet("type")) {
                if (source.isSet("dialogues") || source.isSet("placements")) {
                    logger.warning("File '" + fileName + "' has no 'type' so it is read for shared snippets only, "
                            + "but it also defines dialogues/placements; those are ignored.");
                }
                continue;
            }

            if (!id.matches(ID_PATTERN)) {
                logger.warning("NPC file '" + fileName + "' resolves to an invalid id '" + id
                        + "' (allowed: a-z, 0-9, '.', '_', '-'); skipping the file.");
                continue;
            }
            String prior = npcSources.get(id);
            if (prior != null) {
                duplicates.add(new Duplicate("npc", id, prior, fileName));
                logger.warning("Duplicate npc id '" + id + "' in " + fileName
                        + " (already defined in " + prior + "); keeping the first.");
                continue;
            }
            npcSources.put(id, fileName);

            copyNpcFields(source, npcsOut.createSection(id));
            mergeDialogues(source, id, fileName, dialoguesOut, dialogueSources, duplicates, logger);
            addPlacements(source, id, placements);
        }

        merged.set("placements", placements);
        return new LoadResult(merged, duplicates);
    }

    private static void copyNpcFields(ConfigurationSection source, ConfigurationSection target) {
        for (String key : source.getKeys(false)) {
            if (NPC_RESERVED.contains(key)) continue;
            Object value = source.get(key);
            if (value instanceof ConfigurationSection child) {
                copySection(child, target.createSection(key));
            } else {
                target.set(key, value);
            }
        }
    }

    private static void mergeDialogues(
            ConfigurationSection source, String npcId, String fileName, ConfigurationSection target,
            Map<String, String> seen, List<Duplicate> duplicates, Logger logger) {
        ConfigurationSection section = source.getConfigurationSection("dialogues");
        if (section == null) return;
        for (String dialogueId : section.getKeys(false)) {
            ConfigurationSection def = section.getConfigurationSection(dialogueId);
            if (def == null) continue;
            String qualified = npcId + ":" + dialogueId;
            String prior = seen.get(qualified);
            if (prior != null) {
                duplicates.add(new Duplicate("dialogue", qualified, prior, fileName));
                logger.warning("Duplicate dialogue id '" + qualified + "' in " + fileName
                        + " (already defined in " + prior + "); keeping the first.");
                continue;
            }
            seen.put(qualified, fileName);
            copySection(def, target.createSection(qualified));
        }
    }

    private static void addPlacements(ConfigurationSection source, String npcId, List<Object> placements) {
        for (Map<?, ?> raw : source.getMapList("placements")) {
            Map<String, Object> placement = new LinkedHashMap<>();
            for (Map.Entry<?, ?> entry : raw.entrySet()) {
                placement.put(String.valueOf(entry.getKey()), entry.getValue());
            }
            placement.put("npc", npcId);
            placements.add(placement);
        }
    }

    private static void mergeSnippets(
            ConfigurationSection source, String fileName, ConfigurationSection target,
            Map<String, String> seen, List<Duplicate> duplicates, Logger logger) {
        ConfigurationSection section = source.getConfigurationSection("snippets");
        if (section == null) return;
        for (String id : section.getKeys(false)) {
            ConfigurationSection entry = section.getConfigurationSection(id);
            if (entry == null) continue;
            String prior = seen.get(id);
            if (prior != null) {
                duplicates.add(new Duplicate("snippet", id, prior, fileName));
                logger.warning("Duplicate snippet id '" + id + "' in " + fileName
                        + " (already defined in " + prior + "); keeping the first.");
                continue;
            }
            seen.put(id, fileName);
            copySection(entry, target.createSection(id));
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

    private static void copyIfSet(ConfigurationSection from, ConfigurationSection to, String key) {
        if (from.isSet(key)) {
            to.set(key, from.get(key));
        }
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
