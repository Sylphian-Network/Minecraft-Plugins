package net.sylphian.minecraft.quests.support;

import org.jspecify.annotations.Nullable;

/** Type-appropriate zero values, so a proxy never returns null for a primitive return type. */
final class Defaults {

    private Defaults() {
    }

    static @Nullable Object forType(Class<?> type) {
        if (!type.isPrimitive()) return null;
        if (type == boolean.class) return false;
        if (type == char.class) return '\0';
        if (type == byte.class) return (byte) 0;
        if (type == short.class) return (short) 0;
        if (type == int.class) return 0;
        if (type == long.class) return 0L;
        if (type == float.class) return 0f;
        if (type == double.class) return 0d;
        return null;
    }
}
