package net.sylphian.minecraft.npcs.dialogue;

import net.sylphian.minecraft.npcs.api.DialogueActionHandler;
import net.sylphian.minecraft.npcs.api.DialogueConditionResolver;
import org.bukkit.entity.Player;
import org.jspecify.annotations.Nullable;

import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Logger;

/**
 * Registry of module-provided dialogue condition resolvers and action handlers.
 * Shared by {@link DialogueService} (which evaluates {@code show-if} and dispatches
 * {@code custom} actions) and the NPC API (through which other modules register). An
 * unknown prefix or verb is treated as "hidden" / "no-op" and warned about once.
 */
public final class DialogueExtensions {

    private final Logger logger;
    private final Map<String, DialogueConditionResolver> conditions = new ConcurrentHashMap<>();
    private final Map<String, DialogueActionHandler> actions = new ConcurrentHashMap<>();
    private final Set<String> warned = ConcurrentHashMap.newKeySet();

    public DialogueExtensions(Logger logger) {
        this.logger = logger;
    }

    public void registerCondition(String prefix, DialogueConditionResolver resolver) {
        conditions.put(prefix.toLowerCase(Locale.ROOT), resolver);
    }

    public void unregisterCondition(String prefix) {
        conditions.remove(prefix.toLowerCase(Locale.ROOT));
    }

    public void registerAction(String verb, DialogueActionHandler handler) {
        actions.put(verb.toLowerCase(Locale.ROOT), handler);
    }

    public void unregisterAction(String verb) {
        actions.remove(verb.toLowerCase(Locale.ROOT));
    }

    /** Clears the once-only warning memory so a reload re-warns about unresolved prefixes/verbs. */
    public void clearWarnings() {
        warned.clear();
    }

    /**
     * @param showIf a {@code prefix:arg} condition, or null/blank for always visible
     * @return true if the choice should be shown; false for an unknown prefix
     */
    public boolean visible(Player player, @Nullable String showIf) {
        if (showIf == null || showIf.isBlank()) return true;
        int colon = showIf.indexOf(':');
        String prefix = (colon < 0 ? showIf : showIf.substring(0, colon)).trim().toLowerCase(Locale.ROOT);
        String arg = colon < 0 ? "" : showIf.substring(colon + 1).trim();
        DialogueConditionResolver resolver = conditions.get(prefix);
        if (resolver == null) {
            warnOnce("condition:" + prefix,
                    "Dialogue show-if uses unknown condition '" + prefix + "'; hiding the choice.");
            return false;
        }
        return resolver.test(player, arg);
    }

    /** Runs the handler registered for the verb, if any. */
    public void run(Player player, String verb, String arg) {
        DialogueActionHandler handler = actions.get(verb.toLowerCase(Locale.ROOT));
        if (handler == null) {
            warnOnce("action:" + verb, "Dialogue custom action '" + verb + "' has no handler; ignoring it.");
            return;
        }
        handler.run(player, arg);
    }

    private void warnOnce(String key, String message) {
        if (warned.add(key)) {
            logger.warning(message);
        }
    }
}
