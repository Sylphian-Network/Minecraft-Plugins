package net.sylphian.minecraft.npcs.config;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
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
     * Writes the JSON report to {@code validation-report.json} in the data folder.
     *
     * @return the written file, or null if writing failed
     */
    public static File writeReport(File dataFolder, List<Issue> issues, Logger logger) {
        File file = new File(dataFolder, REPORT_FILE);
        try {
            Files.writeString(file.toPath(), toJson(issues), StandardCharsets.UTF_8);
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
