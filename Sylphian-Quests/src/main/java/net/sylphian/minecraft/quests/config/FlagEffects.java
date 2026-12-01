package net.sylphian.minecraft.quests.config;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The flag changes a quest applies at one point in its lifecycle. Written in the same
 * transaction as the acceptance or completion they belong to, all-or-nothing.
 *
 * @param set   flag keys to assign an absolute value
 * @param clear flag keys to remove
 * @param add   flag keys to increment by a delta; only valid for numeric flags
 */
public record FlagEffects(
        Map<String, String> set,
        List<String> clear,
        Map<String, Long> add) {

    public static final FlagEffects NONE = new FlagEffects(Map.of(), List.of(), Map.of());

    public boolean isEmpty() {
        return set.isEmpty() && clear.isEmpty() && add.isEmpty();
    }

    /**
     * Returns every flag key this touches.
     *
     * @return the keys, in set / clear / add order
     */
    public Set<String> keys() {
        Set<String> keys = new LinkedHashSet<>(set.keySet());
        keys.addAll(clear);
        keys.addAll(add.keySet());
        return keys;
    }
}
