package net.sylphian.minecraft.npcs.config;

import org.jspecify.annotations.Nullable;

import java.util.Locale;

/**
 * A single action an NPC or dialogue choice can perform, parsed from a config string.
 *
 * <p>String forms: {@code "command: <cmd>"}, {@code "dialogue: <id>"},
 * {@code "goto: <node>"}, {@code "close"}, {@code "custom: <verb> <arg>"}.</p>
 */
public sealed interface NpcAction
        permits NpcAction.RunCommand, NpcAction.OpenDialogue, NpcAction.GotoNode,
        NpcAction.Close, NpcAction.Custom {

    /** Runs a command as the interacting player. */
    record RunCommand(String command) implements NpcAction {}

    /** Opens another dialogue by id. */
    record OpenDialogue(String dialogueId) implements NpcAction {}

    /** Jumps to another node within the current dialogue. */
    record GotoNode(String nodeId) implements NpcAction {}

    /** Ends the current dialogue session. */
    record Close() implements NpcAction {}

    /** Runs a module-registered dialogue action verb with an argument. */
    record Custom(String verb, String arg) implements NpcAction {}

    /**
     * Parses a config action string.
     *
     * @param raw the raw action string
     * @return the parsed action, or {@code null} if the form is unrecognised
     */
    static @Nullable NpcAction parse(@Nullable String raw) {
        if (raw == null) return null;
        String value = raw.trim();
        if (value.equalsIgnoreCase("close")) return new Close();

        int colon = value.indexOf(':');
        if (colon < 0) return null;
        String verb = value.substring(0, colon).trim().toLowerCase(Locale.ROOT);
        String arg = value.substring(colon + 1).trim();
        if (arg.isEmpty()) return null;

        return switch (verb) {
            case "command" -> new RunCommand(arg);
            case "dialogue" -> new OpenDialogue(arg);
            case "goto" -> new GotoNode(arg);
            case "custom" -> {
                String[] parts = arg.split("\\s+", 2);
                yield new Custom(parts[0], parts.length > 1 ? parts[1] : "");
            }
            default -> null;
        };
    }
}
