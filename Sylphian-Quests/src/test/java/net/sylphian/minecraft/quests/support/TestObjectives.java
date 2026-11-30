package net.sylphian.minecraft.quests.support;

import net.sylphian.minecraft.quests.api.ObjectiveContext;
import net.sylphian.minecraft.quests.api.ObjectiveServices;
import net.sylphian.minecraft.quests.api.ObjectiveType;
import net.sylphian.minecraft.quests.api.QuestObjective;
import net.sylphian.minecraft.quests.api.QuestObjectiveRegistry;
import net.sylphian.minecraft.quests.api.TurnInResult;
import org.bukkit.entity.Player;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Two contributed objective kinds that need no live server, covering both tracking models.
 *
 * <p>{@code quota} is event-tracked and token-matched. {@code toggle} is a snapshot read
 * from {@link #satisfy}, needing neither an inventory nor the skills plugin.</p>
 */
public final class TestObjectives {

    public static final String NAMESPACE = "test-objectives";

    private static final Set<String> SATISFIED = ConcurrentHashMap.newKeySet();
    private static final Set<String> REFUSING = ConcurrentHashMap.newKeySet();
    private static final List<String> TURN_INS = new CopyOnWriteArrayList<>();
    private static final List<String> ROLLBACKS = new CopyOnWriteArrayList<>();

    private TestObjectives() {
    }

    /** Registers both kinds and clears any state left by a previous test. */
    public static void register() {
        reset();
        QuestObjectiveRegistry.register(new QuotaType());
        QuestObjectiveRegistry.register(new ToggleType());
    }

    /** Unregisters both kinds and clears their state. */
    public static void unregister() {
        QuestObjectiveRegistry.unregister(NAMESPACE);
        reset();
    }

    public static void reset() {
        SATISFIED.clear();
        REFUSING.clear();
        TURN_INS.clear();
        ROLLBACKS.clear();
    }

    /** Makes a {@code quota} objective's turn-in hook refuse, as a lapsed collect would. */
    public static void refuse(String token) {
        REFUSING.add(token);
    }

    /** Marks a {@code toggle} objective's key as met. */
    public static void satisfy(String key) {
        SATISFIED.add(key);
    }

    /** Marks a {@code toggle} objective's key as no longer met. */
    public static void unsatisfy(String key) {
        SATISFIED.remove(key);
    }

    /** @return the objective ids whose turn-in hook has run, in order */
    public static List<String> turnIns() {
        return List.copyOf(TURN_INS);
    }

    /** @return the objective ids whose turn-in hook has been rolled back, in order */
    public static List<String> rollbacks() {
        return List.copyOf(ROLLBACKS);
    }

    record QuotaObjective(String id, String token, int amount) implements QuestObjective {
        @Override public String typeId() { return "quota"; }
        @Override public boolean eventTracked() { return true; }
        @Override public int requiredCount() { return amount; }
        @Override public int current(Player player, int stored, ObjectiveServices services) { return stored; }
        @Override public String label(Player player) { return "Collect " + amount + " " + token; }
        @Override public boolean matches(String candidate) { return token.equals("any") || token.equals(candidate); }

        @Override
        public TurnInResult onTurnIn(Player player, ObjectiveServices services) {
            if (REFUSING.contains(token)) return TurnInResult.refused("The " + token + " is no longer yours.");
            TURN_INS.add(id);
            return TurnInResult.consumed(p -> ROLLBACKS.add(id));
        }
    }

    record ToggleObjective(String id, String key) implements QuestObjective {
        @Override public String typeId() { return "toggle"; }
        @Override public boolean eventTracked() { return false; }
        @Override public int requiredCount() { return 1; }
        @Override public int current(Player player, int stored, ObjectiveServices services) {
            return SATISFIED.contains(key) ? 1 : 0;
        }
        @Override public String label(Player player) { return "Toggle " + key; }

        @Override
        public TurnInResult onTurnIn(Player player, ObjectiveServices services) {
            TURN_INS.add(id);
            return TurnInResult.ok();
        }
    }

    private static final class QuotaType implements ObjectiveType {
        @Override public String typeId() { return "quota"; }
        @Override public String namespace() { return NAMESPACE; }

        @Override
        public @Nullable QuestObjective parse(ObjectiveContext ctx) {
            String token = ctx.string("token");
            if (token == null) return null;
            return new QuotaObjective(ctx.idOr("quota:" + token), token, ctx.integer("amount", 1));
        }
    }

    private static final class ToggleType implements ObjectiveType {
        @Override public String typeId() { return "toggle"; }
        @Override public String namespace() { return NAMESPACE; }

        @Override
        public @Nullable QuestObjective parse(ObjectiveContext ctx) {
            String key = ctx.string("key");
            if (key == null) return null;
            return new ToggleObjective(ctx.idOr("toggle:" + key), key);
        }
    }
}
