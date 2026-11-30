package net.sylphian.minecraft.quests.api;

import org.jspecify.annotations.Nullable;

import java.util.function.Predicate;

/**
 * The environment an {@link ObjectiveType} validates an objective against: whether the
 * optional backing plugins are present, and a location label for any issue raised.
 *
 * @param where         a short location label, e.g. {@code "quest 'into-the-mine'"}
 * @param skillsPresent whether Sylphian-Skills is installed
 * @param knownItem     item-existence check, or null when Sylphian-Items is absent
 */
public record ObjectiveValidation(String where, boolean skillsPresent, @Nullable Predicate<String> knownItem) {

    /** @return true if an item id is known, or if item checking is unavailable (no false alarms) */
    public boolean itemKnown(String itemId) {
        return knownItem == null || knownItem.test(itemId);
    }
}
