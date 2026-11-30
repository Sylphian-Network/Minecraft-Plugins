package net.sylphian.minecraft.quests.service;

import net.sylphian.minecraft.quests.item.QuestItemMatcher;
import org.bukkit.entity.Player;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Evaluates a condition expression against a player's quest state. One grammar, shared by
 * questline branch edges, quest {@code requires}, objective and reward gates, and the NPC
 * dialogue condition providers.
 *
 * <p>Grammar:</p>
 * <pre>
 * expr := 'and' '(' list ')' | 'or' '(' list ')' | 'not' '(' expr ')' | leaf
 * list := expr (',' expr)*
 * leaf := 'flag' ':' key [op value] | 'quest-complete' ':' id | 'quest-active' ':' id
 *       | 'permission' ':' node | 'has-item' ':' namespacedId
 * op   := '=' | '!=' | '&gt;' | '&gt;=' | '&lt;' | '&lt;='
 * </pre>
 *
 * <p><strong>An unset flag satisfies no comparison.</strong> {@code flag:k=v},
 * {@code flag:k!=v} and every ordering operator are false when {@code k} has never been set,
 * so a player who has not made a choice falls into no branch. Absence is tested with
 * {@code not(flag:k)}. Never use a bare {@code !=} as an "else" branch: write both sides
 * explicitly, or an undecided player matches the else.</p>
 */
public final class QuestConditions {

    private static final int MAX_DEPTH = 8;

    private QuestConditions() {
    }

    /**
     * Evaluates a condition.
     *
     * @param player    the player, for {@code permission} and {@code has-item}; null where no
     *                  player is in scope, which makes those two leaves false rather than throwing
     * @param state     the player's quest state
     * @param condition the expression, or null/blank for "always true"
     * @return true if the condition holds; false for anything unparseable
     */
    public static boolean test(@Nullable Player player, PlayerQuestState state, @Nullable String condition) {
        if (condition == null || condition.isBlank()) return true;
        try {
            return evaluate(player, state, condition.trim(), 0);
        } catch (MalformedCondition e) {
            return false;
        }
    }

    /**
     * Checks an expression parses, without needing a player or any state.
     *
     * @param condition the expression to check
     * @return null if it parses, otherwise why it does not
     */
    public static @Nullable String syntaxError(@Nullable String condition) {
        if (condition == null || condition.isBlank()) return null;
        try {
            parseOnly(condition.trim(), 0);
            return null;
        } catch (MalformedCondition e) {
            return e.getMessage();
        }
    }

    /**
     * Collects the quest ids a condition depends on through {@code quest-complete}, for
     * dependency and cycle analysis. {@code flag} leaves are not reported.
     *
     * @param condition the expression to scan
     * @return the referenced quest ids, empty when there are none or the expression is malformed
     */
    public static List<String> completionDependencies(@Nullable String condition) {
        List<String> ids = new ArrayList<>();
        if (condition == null || condition.isBlank()) return ids;
        try {
            collectCompletions(condition.trim(), 0, ids);
        } catch (MalformedCondition e) {
            return List.of();
        }
        return ids;
    }

    /**
     * Collects the flag keys a condition reads.
     *
     * @param condition the expression to scan
     * @return the referenced flag keys, empty when there are none or the expression is malformed
     */
    public static List<String> readFlags(@Nullable String condition) {
        List<String> keys = new ArrayList<>();
        if (condition == null || condition.isBlank()) return keys;
        try {
            collectFlagReads(condition.trim(), 0, keys);
        } catch (MalformedCondition e) {
            return List.of();
        }
        return keys;
    }

    /**
     * Returns every {@code flag:} comparison in an expression, for value validation.
     *
     * @param condition the expression to scan
     * @return one entry per flag leaf, empty when the expression is malformed
     */
    public static List<FlagRead> flagReads(@Nullable String condition) {
        List<FlagRead> reads = new ArrayList<>();
        if (condition == null || condition.isBlank()) return reads;
        try {
            collectFlagComparisons(condition.trim(), 0, reads);
        } catch (MalformedCondition e) {
            return List.of();
        }
        return reads;
    }

    /**
     * One {@code flag:} leaf as written.
     *
     * @param key      the flag key
     * @param operator the operator token, or null for a bare presence test
     * @param value    the compared value, empty for a presence test
     * @param numeric  true when the operator is an ordering comparison
     */
    public record FlagRead(String key, @Nullable String operator, String value, boolean numeric) {

        /** @return true if this is a bare presence test with no operator */
        public boolean isPresenceTest() {
            return operator == null;
        }
    }

    /** @return true if the expression uses {@code !=}, which never matches an unset flag */
    public static boolean usesInequality(@Nullable String condition) {
        return condition != null && condition.contains("!=");
    }

    private static boolean evaluate(@Nullable Player player, PlayerQuestState state, String expr, int depth) {
        guardDepth(depth);
        Combinator combinator = Combinator.of(expr);
        if (combinator == null) return leaf(player, state, expr);

        List<String> parts = splitArguments(combinator.body(expr));
        return switch (combinator) {
            case AND -> {
                for (String part : parts) {
                    if (!evaluate(player, state, part, depth + 1)) yield false;
                }
                yield true;
            }
            case OR -> {
                for (String part : parts) {
                    if (evaluate(player, state, part, depth + 1)) yield true;
                }
                yield false;
            }
            case NOT -> {
                if (parts.size() != 1) throw new MalformedCondition("not(...) takes exactly one condition");
                yield !evaluate(player, state, parts.getFirst(), depth + 1);
            }
        };
    }

    private static void parseOnly(String expr, int depth) {
        guardDepth(depth);
        Combinator combinator = Combinator.of(expr);
        if (combinator == null) {
            checkLeaf(expr);
            return;
        }
        List<String> parts = splitArguments(combinator.body(expr));
        if (combinator == Combinator.NOT && parts.size() != 1) {
            throw new MalformedCondition("not(...) takes exactly one condition");
        }
        for (String part : parts) {
            parseOnly(part, depth + 1);
        }
    }

    private static void collectCompletions(String expr, int depth, List<String> into) {
        guardDepth(depth);
        Combinator combinator = Combinator.of(expr);
        if (combinator == null) {
            Leaf leaf = Leaf.split(expr);
            if (leaf.prefix().equals("quest-complete") && !leaf.arg().isEmpty()) {
                into.add(leaf.arg());
            }
            return;
        }
        for (String part : splitArguments(combinator.body(expr))) {
            collectCompletions(part, depth + 1, into);
        }
    }

    private static void collectFlagReads(String expr, int depth, List<String> into) {
        for (FlagRead read : collect(expr, depth)) {
            into.add(read.key());
        }
    }

    private static void collectFlagComparisons(String expr, int depth, List<FlagRead> into) {
        into.addAll(collect(expr, depth));
    }

    private static List<FlagRead> collect(String expr, int depth) {
        guardDepth(depth);
        List<FlagRead> reads = new ArrayList<>();
        Combinator combinator = Combinator.of(expr);
        if (combinator == null) {
            Leaf leaf = Leaf.split(expr);
            if (leaf.prefix().equals("flag")) {
                Comparison comparison = Comparison.split(leaf.arg());
                reads.add(new FlagRead(
                        comparison.key(),
                        comparison.operator() == null ? null : comparison.operator().token,
                        comparison.value(),
                        comparison.operator() != null && comparison.operator().numeric));
            }
            return reads;
        }
        for (String part : splitArguments(combinator.body(expr))) {
            reads.addAll(collect(part, depth + 1));
        }
        return reads;
    }

    private static void guardDepth(int depth) {
        if (depth > MAX_DEPTH) {
            throw new MalformedCondition("condition nests deeper than " + MAX_DEPTH + " levels");
        }
    }

    private static boolean leaf(@Nullable Player player, PlayerQuestState state, String expr) {
        Leaf leaf = Leaf.split(expr);
        return switch (leaf.prefix()) {
            case "quest-complete" -> state.isCompleted(leaf.arg());
            case "quest-active" -> state.isActive(leaf.arg());
            case "flag" -> flagHolds(state, leaf.arg());
            case "permission" -> player != null && player.hasPermission(leaf.arg());
            case "has-item" -> player != null && QuestItemMatcher.count(player, leaf.arg()) > 0;
            default -> throw new MalformedCondition("unknown condition prefix '" + leaf.prefix() + "'");
        };
    }

    private static void checkLeaf(String expr) {
        Leaf leaf = Leaf.split(expr);
        switch (leaf.prefix()) {
            case "quest-complete", "quest-active", "permission", "has-item" -> {
                if (leaf.arg().isEmpty()) {
                    throw new MalformedCondition(leaf.prefix() + ": needs an argument");
                }
            }
            case "flag" -> checkFlagLeaf(leaf.arg());
            default -> throw new MalformedCondition("unknown condition prefix '" + leaf.prefix() + "'");
        }
    }

    private static void checkFlagLeaf(String arg) {
        Comparison comparison = Comparison.split(arg);
        if (comparison.key().isEmpty()) {
            throw new MalformedCondition("flag: needs a key");
        }
        if (comparison.operator() == null) return;
        if (comparison.value().isEmpty()) {
            throw new MalformedCondition("flag:" + comparison.key() + comparison.operator().token + " needs a value");
        }
        if (comparison.operator().numeric && !isNumber(comparison.value())) {
            throw new MalformedCondition("'" + comparison.value() + "' is not a number");
        }
    }

    /** Evaluates the part after {@code flag:}. An unset flag satisfies no operator. */
    private static boolean flagHolds(PlayerQuestState state, String arg) {
        Comparison comparison = Comparison.split(arg);
        String stored = state.flag(comparison.key());
        if (comparison.operator() == null) {
            return stored != null && !stored.equalsIgnoreCase("false");
        }
        if (stored == null) return false;

        if (!comparison.operator().numeric) {
            boolean equal = stored.equals(comparison.value());
            return comparison.operator() == Operator.EQ ? equal : !equal;
        }
        Double left = number(stored);
        Double right = number(comparison.value());
        if (left == null || right == null) return false;
        int cmp = Double.compare(left, right);
        return switch (comparison.operator()) {
            case GT -> cmp > 0;
            case GTE -> cmp >= 0;
            case LT -> cmp < 0;
            case LTE -> cmp <= 0;
            default -> false;
        };
    }

    /**
     * Splits a combinator's argument list on top-level commas, so a nested {@code and(a,b)}
     * inside an {@code or(...)} stays one argument.
     */
    private static List<String> splitArguments(String body) {
        List<String> parts = new ArrayList<>();
        int depth = 0;
        int start = 0;
        for (int i = 0; i < body.length(); i++) {
            char c = body.charAt(i);
            if (c == '(') {
                depth++;
            } else if (c == ')') {
                depth--;
                if (depth < 0) throw new MalformedCondition("unbalanced ')'");
            } else if (c == ',' && depth == 0) {
                addPart(parts, body.substring(start, i));
                start = i + 1;
            }
        }
        if (depth != 0) throw new MalformedCondition("unbalanced '('");
        addPart(parts, body.substring(start));
        return parts;
    }

    private static void addPart(List<String> parts, String raw) {
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) throw new MalformedCondition("empty condition in an argument list");
        parts.add(trimmed);
    }

    private enum Combinator {
        AND("and"), OR("or"), NOT("not");

        private final String token;

        Combinator(String token) {
            this.token = token;
        }

        static @Nullable Combinator of(String expr) {
            String lower = expr.toLowerCase(Locale.ROOT);
            for (Combinator combinator : values()) {
                if (!lower.startsWith(combinator.token + "(")) continue;
                // an opened combinator that never closes is a missing bracket, not a leaf whose
                // prefix happens to read "and(flag"; say so rather than blaming the prefix
                if (!expr.endsWith(")")) {
                    throw new MalformedCondition("unbalanced '(' in '" + expr + "'");
                }
                return combinator;
            }
            return null;
        }

        String body(String expr) {
            return expr.substring(token.length() + 1, expr.length() - 1);
        }
    }

    private enum Operator {
        EQ("=", false), NEQ("!=", false),
        GTE(">=", true), LTE("<=", true), GT(">", true), LT("<", true);

        private final String token;
        private final boolean numeric;

        Operator(String token, boolean numeric) {
            this.token = token;
            this.numeric = numeric;
        }
    }

    /** A condition split into its prefix and the argument after the first colon. */
    private record Leaf(String prefix, String arg) {

        static Leaf split(String expr) {
            int colon = expr.indexOf(':');
            if (colon < 0) {
                throw new MalformedCondition("'" + expr + "' is not a condition (expected prefix:argument)");
            }
            return new Leaf(
                    expr.substring(0, colon).trim().toLowerCase(Locale.ROOT),
                    expr.substring(colon + 1).trim());
        }
    }

    /** The part after {@code flag:}, split into key, operator and value. */
    private record Comparison(String key, @Nullable Operator operator, String value) {

        static Comparison split(String arg) {
            // longest tokens first so '>=' is not read as '>', and '!=' not as '='
            for (Operator operator : new Operator[]{Operator.NEQ, Operator.GTE, Operator.LTE,
                    Operator.EQ, Operator.GT, Operator.LT}) {
                int at = arg.indexOf(operator.token);
                if (at >= 0) {
                    return new Comparison(
                            arg.substring(0, at).trim(),
                            operator,
                            arg.substring(at + operator.token.length()).trim());
                }
            }
            return new Comparison(arg.trim(), null, "");
        }
    }

    private static @Nullable Double number(String raw) {
        try {
            return Double.valueOf(raw.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static boolean isNumber(String raw) {
        return number(raw) != null;
    }

    /** Thrown while parsing; turned into either false (evaluation) or a message (validation). */
    private static final class MalformedCondition extends RuntimeException {
        MalformedCondition(String message) {
            super(message);
        }
    }
}
