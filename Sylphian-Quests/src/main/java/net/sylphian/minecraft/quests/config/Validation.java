package net.sylphian.minecraft.quests.config;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Instant;
import java.util.List;
import java.util.StringJoiner;
import java.util.logging.Logger;

/** Shared helpers for reporting a list of validation {@link Issue}s. */
public final class Validation {

    private static final String REPORT_FILE = "validation-report.json";

    private Validation() {
    }

    public static long errorCount(List<Issue> issues) {
        return issues.stream().filter(issue -> issue.severity() == Issue.Severity.ERROR).count();
    }

    public static boolean hasErrors(List<Issue> issues) {
        return errorCount(issues) > 0;
    }

    /** Logs a one-line summary followed by each issue, at WARNING when any error is present. */
    public static void log(List<Issue> issues, Logger logger, String label) {
        long errors = errorCount(issues);
        long warns = issues.size() - errors;
        if (issues.isEmpty()) {
            logger.info(label + ": no problems found.");
            return;
        }
        logger.warning(label + ": " + errors + " error(s), " + warns + " warning(s).");
        for (Issue issue : issues) {
            logger.warning("  [" + issue.severity() + "] " + issue.where() + ": " + issue.message());
        }
    }

    /** Serialises the issues to a JSON array of {@code {severity, where, message}} objects. */
    public static String toJson(List<Issue> issues) {
        StringJoiner joiner = new StringJoiner(",\n  ", "[\n  ", "\n]");
        for (Issue issue : issues) {
            joiner.add("{\"severity\": \"" + issue.severity() + "\", \"where\": \"" + escape(issue.where())
                    + "\", \"message\": \"" + escape(issue.message()) + "\"}");
        }
        return issues.isEmpty() ? "[]" : joiner.toString();
    }

    /**
     * Builds the full validation report: a wrapper object carrying a generation timestamp,
     * an overall {@code status} ({@code valid}/{@code warnings}/{@code errors}), a summary of
     * how much content was checked, and the {@code issues} array.
     *
     * @param config the content that was checked, for the quest/questline counts
     * @param issues every finding, in discovery order
     * @return the report as JSON; a clean run still yields the full object, not an empty array
     */
    public static String report(QuestConfig config, List<Issue> issues) {
        long errors = errorCount(issues);
        long warns = issues.size() - errors;
        String status = errors > 0 ? "errors" : warns > 0 ? "warnings" : "valid";
        return "{\n"
                + "  \"generated\": \"" + Instant.now() + "\",\n"
                + "  \"status\": \"" + status + "\",\n"
                + "  \"summary\": {\"quests\": " + config.quests().size()
                        + ", \"questlines\": " + config.questlines().size()
                        + ", \"errors\": " + errors + ", \"warnings\": " + warns + "},\n"
                + "  \"issues\": " + toJson(issues) + "\n"
                + "}\n";
    }

    /**
     * Writes the full validation report to {@code validation-report.json} in the data folder.
     *
     * @return the written file, or null if writing failed
     */
    public static File writeReport(File dataFolder, QuestConfig config, List<Issue> issues, Logger logger) {
        File file = new File(dataFolder, REPORT_FILE);
        try {
            Files.writeString(file.toPath(), report(config, issues), StandardCharsets.UTF_8);
            return file;
        } catch (IOException e) {
            logger.warning("Failed to write validation report: " + e.getMessage());
            return null;
        }
    }

    private static String escape(String value) {
        return value.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
