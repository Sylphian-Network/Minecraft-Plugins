package net.sylphian.minecraft.quests.objective;

import net.sylphian.minecraft.quests.api.ObjectiveContext;
import net.sylphian.minecraft.quests.api.ObjectiveType;
import net.sylphian.minecraft.quests.api.QuestObjective;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.entity.EntityType;
import org.jspecify.annotations.Nullable;

import java.util.Locale;

/** Parses {@code type: kill} objectives, resolving the entity through the Bukkit registry. */
public final class KillObjectiveType implements ObjectiveType {

    @Override public String typeId() { return "kill"; }
    @Override public String namespace() { return "sylphian-quests"; }

    @Override
    public @Nullable QuestObjective parse(ObjectiveContext ctx) {
        EntityType entity = parseEntity(ctx.string("entity"));
        int amount = ctx.integer("amount", 1);
        if (entity == null) {
            ctx.warn("kill objective has an unknown 'entity'; skipping it.");
            return null;
        }
        return new KillObjective(ctx.idOr("kill:" + entity.name().toLowerCase(Locale.ROOT)), entity, Math.max(1, amount));
    }

    private static @Nullable EntityType parseEntity(@Nullable String raw) {
        if (raw == null || raw.isBlank()) return null;
        String value = raw.trim().toLowerCase(Locale.ROOT);
        NamespacedKey key = value.indexOf(':') < 0 ? NamespacedKey.minecraft(value) : NamespacedKey.fromString(value);
        if (key == null) return null;
        return Registry.ENTITY_TYPE.get(key);
    }
}
