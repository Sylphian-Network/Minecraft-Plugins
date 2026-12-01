package net.sylphian.minecraft.quests.api;

import org.jspecify.annotations.Nullable;

import java.util.Map;
import java.util.logging.Logger;

/**
 * The raw material for parsing one objective: its YAML map plus the owning quest id,
 * any explicit {@code id:}, and a logger for lenient warnings. Passed to
 * {@link ObjectiveType#parse}. The getters coerce tolerantly: a missing or wrong-typed
 * value yields the fallback, never throws.
 *
 * @param raw        the objective's YAML map
 * @param questId    the id of the quest the objective belongs to
 * @param explicitId the objective's explicit {@code id:}, or null to derive one
 * @param logger     the logger for skip warnings
 */
public record ObjectiveContext(Map<?, ?> raw, String questId, @Nullable String explicitId, Logger logger) {

    /** @return the string value at {@code key}, or null if absent */
    public @Nullable String string(String key) {
        Object value = raw.get(key);
        return value == null ? null : value.toString();
    }

    /** @return the int value at {@code key}, or {@code fallback} if absent or not numeric */
    public int integer(String key, int fallback) {
        return raw.get(key) instanceof Number number ? number.intValue() : fallback;
    }

    /** @return the explicit id trimmed, or {@code derived} when none was given */
    public String idOr(String derived) {
        return explicitId != null ? explicitId.trim() : derived;
    }

    /** Logs a skip warning prefixed with the quest id. */
    public void warn(String message) {
        logger.warning("Quest '" + questId + "' " + message);
    }
}
