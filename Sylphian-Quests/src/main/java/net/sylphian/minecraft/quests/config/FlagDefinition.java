package net.sylphian.minecraft.quests.config;

import java.util.List;
import java.util.Locale;

/**
 * A declared story flag. Every flag a quest or dialogue reads or writes must be declared;
 * the validator rejects any key or value that is not.
 *
 * @param key         the flag key
 * @param type        what kind of value it holds
 * @param values      the permitted values for a {@link Type#CHOICE} flag; empty for others
 * @param writtenBy   who is expected to write it
 * @param description free text for authors; not shown to players
 */
public record FlagDefinition(
        String key,
        Type type,
        List<String> values,
        Writer writtenBy,
        String description) {

    /** The kind of value a flag holds. */
    public enum Type {
        /** One of a fixed set of values. */
        CHOICE,
        /** "true" or "false". */
        BOOLEAN,
        /** A number, comparable with the ordering operators and incrementable. */
        NUMBER;

        /**
         * @param raw the configured token, case-insensitive
         * @return the matching type, or null if the token is not a type
         */
        public static Type parse(String raw) {
            for (Type type : values()) {
                if (type.name().equalsIgnoreCase(raw.trim())) return type;
            }
            return null;
        }
    }

    /** Who is expected to write a flag, which decides whether an unwritten flag is suspicious. */
    public enum Writer {
        /** Written by a quest lifecycle hook; the validator warns if no quest writes it. */
        QUEST,
        /** Written by NPC dialogue, which the validator cannot see; never warned about. */
        NPC,
        /** Written from either side. */
        EITHER;

        /**
         * @param raw the configured token, case-insensitive
         * @return the matching writer, or null if the token is not a writer
         */
        public static Writer parse(String raw) {
            for (Writer writer : values()) {
                if (writer.name().equalsIgnoreCase(raw.trim())) return writer;
            }
            return null;
        }
    }

    /**
     * Checks a value against this flag's declared shape.
     *
     * @param value the value to test
     * @return null if the value is allowed, otherwise why it is not
     */
    public String rejectValue(String value) {
        return switch (type) {
            case CHOICE -> values.contains(value) ? null
                    : "'" + value + "' is not one of the declared values " + values;
            case BOOLEAN -> value.equalsIgnoreCase("true") || value.equalsIgnoreCase("false") ? null
                    : "'" + value + "' is not 'true' or 'false'";
            case NUMBER -> isNumber(value) ? null : "'" + value + "' is not a number";
        };
    }

    /** @return true if this flag can be compared with the ordering operators and incremented */
    public boolean isNumeric() {
        return type == Type.NUMBER;
    }

    private static boolean isNumber(String value) {
        try {
            Double.parseDouble(value.trim());
            return true;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    /** @return the type token as it is written in config */
    public String typeToken() {
        return type.name().toLowerCase(Locale.ROOT);
    }
}
