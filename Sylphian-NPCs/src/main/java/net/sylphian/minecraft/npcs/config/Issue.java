package net.sylphian.minecraft.npcs.config;

/**
 * A single content validation finding.
 *
 * @param severity ERROR (broken reference) or WARN (suspect but tolerated)
 * @param where    a short location label, e.g. {@code "NPC 'banker'"}
 * @param message  what is wrong
 */
public record Issue(Severity severity, String where, String message) {

    public enum Severity {
        ERROR,
        WARN
    }
}
