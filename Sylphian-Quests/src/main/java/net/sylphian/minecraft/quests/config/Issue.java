package net.sylphian.minecraft.quests.config;

/**
 * A single content validation finding.
 *
 * @param severity ERROR (broken reference or cycle) or WARN (suspect but tolerated)
 * @param where    a short location label, e.g. {@code "quest 'into-the-mine'"}
 * @param message  what is wrong
 */
public record Issue(Severity severity, String where, String message) {

    public enum Severity {
        ERROR,
        WARN
    }
}
