package net.sylphian.minecraft.quests.service;

import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.sylphian.minecraft.quests.config.QuestConfig;
import net.sylphian.minecraft.quests.config.QuestDefinition;
import net.sylphian.minecraft.quests.config.QuestlineDefinition;
import net.sylphian.minecraft.quests.config.QuestlineStep;
import net.sylphian.minecraft.quests.config.StepBranch;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.StringJoiner;
import java.util.logging.Logger;

/** Renders the questline graph to Graphviz DOT and JSON for external tooling. */
public final class QuestlineExporter {

    private static final PlainTextComponentSerializer PLAIN = PlainTextComponentSerializer.plainText();

    private QuestlineExporter() {
    }

    /** @return a Graphviz DOT digraph: one cluster per questline, next edges within, requires edges across */
    public static String dot(QuestConfig config) {
        StringBuilder out = new StringBuilder("digraph questlines {\n  rankdir=LR;\n  node [shape=box];\n");
        for (QuestlineDefinition line : config.questlines().values()) {
            out.append("  subgraph cluster_").append(sanitize(line.id())).append(" {\n")
                    .append("    label=\"").append(escape(PLAIN.serialize(line.name()))).append("\";\n");
            for (String questId : line.steps().keySet()) {
                out.append("    \"").append(escape(questId)).append("\";\n");
            }
            out.append("  }\n");
            for (QuestlineStep step : line.steps().values()) {
                for (StepBranch branch : step.next()) {
                    out.append("  \"").append(escape(step.questId())).append("\" -> \"")
                            .append(escape(branch.to())).append("\"");
                    if (branch.condition() != null) {
                        out.append(" [label=\"").append(escape(branch.condition())).append("\"]");
                    }
                    out.append(";\n");
                }
            }
            for (String required : line.requires()) {
                String from = firstStep(config, required);
                String to = firstStep(config, line.id());
                if (from != null && to != null) {
                    out.append("  \"").append(escape(from)).append("\" -> \"").append(escape(to))
                            .append("\" [style=dashed, label=\"requires ").append(escape(required)).append("\"];\n");
                }
            }
        }
        for (QuestDefinition quest : config.quests().values()) {
            for (String required : quest.requires()) {
                out.append("  \"").append(escape(required)).append("\" -> \"").append(escape(quest.id()))
                        .append("\" [style=dotted];\n");
            }
        }
        return out.append("}\n").toString();
    }

    /** @return a JSON object with {@code questlines} and {@code quests} arrays */
    public static String json(QuestConfig config) {
        StringJoiner lines = new StringJoiner(",\n    ", "[\n    ", "\n  ]");
        for (QuestlineDefinition line : config.questlines().values()) {
            StringJoiner steps = new StringJoiner(", ", "[", "]");
            for (QuestlineStep step : line.steps().values()) {
                StringJoiner next = new StringJoiner(", ", "[", "]");
                for (StepBranch branch : step.next()) {
                    next.add(branch.condition() == null
                            ? "{\"to\": \"" + escape(branch.to()) + "\"}"
                            : "{\"to\": \"" + escape(branch.to()) + "\", \"if\": \""
                                    + escape(branch.condition()) + "\"}");
                }
                steps.add("{\"quest\": \"" + escape(step.questId()) + "\", \"next\": " + next + "}");
            }
            lines.add("{\"id\": \"" + escape(line.id()) + "\", \"name\": \"" + escape(PLAIN.serialize(line.name()))
                    + "\", \"requires\": " + jsonArray(line.requires()) + ", \"steps\": " + steps + "}");
        }
        StringJoiner quests = new StringJoiner(",\n    ", "[\n    ", "\n  ]");
        for (QuestDefinition quest : config.quests().values()) {
            quests.add("{\"id\": \"" + escape(quest.id()) + "\", \"giver\": \"" + escape(quest.giverNpc())
                    + "\", \"requires\": " + jsonArray(quest.requires()) + "}");
        }
        String questlinesJson = config.questlines().isEmpty() ? "[]" : lines.toString();
        String questsJson = config.quests().isEmpty() ? "[]" : quests.toString();
        return "{\n  \"questlines\": " + questlinesJson + ",\n  \"quests\": " + questsJson + "\n}\n";
    }

    /**
     * Writes {@code questlines.dot} and {@code questlines.json} to the data folder.
     *
     * @return the written file names, or an empty list if writing failed
     */
    public static List<String> writeExports(File dataFolder, QuestConfig config, Logger logger) {
        List<String> written = new ArrayList<>();
        write(new File(dataFolder, "questlines.dot"), dot(config), logger, written);
        write(new File(dataFolder, "questlines.json"), json(config), logger, written);
        return written;
    }

    private static void write(File file, String content, Logger logger, List<String> written) {
        try {
            Files.writeString(file.toPath(), content, StandardCharsets.UTF_8);
            written.add(file.getName());
        } catch (IOException e) {
            logger.warning("Failed to write " + file.getName() + ": " + e.getMessage());
        }
    }

    private static String firstStep(QuestConfig config, String questlineId) {
        QuestlineDefinition line = config.questlines().get(questlineId);
        if (line == null || line.steps().isEmpty()) return null;
        return line.steps().keySet().iterator().next();
    }

    private static String jsonArray(List<String> values) {
        StringJoiner joiner = new StringJoiner(", ", "[", "]");
        for (String value : values) {
            joiner.add("\"" + escape(value) + "\"");
        }
        return joiner.toString();
    }

    private static String sanitize(String id) {
        return id.replaceAll("[^a-zA-Z0-9_]", "_");
    }

    private static String escape(String value) {
        return value.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
