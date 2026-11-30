package net.sylphian.minecraft.auction.service;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.Arrays;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * Converts item stacks to and from the byte form stored in the database, and derives a plain-text
 * display name. Uses Paper's NBT-complete byte serialization, matching how cooking stations persist
 * items.
 */
public final class ItemCodec {

    private static final int MAX_DISPLAY_LENGTH = 255;

    private ItemCodec() {
    }

    /** Serializes an item to Paper's byte format for storage. */
    public static byte[] serialize(ItemStack item) {
        return item.serializeAsBytes();
    }

    /**
     * Deserializes stored bytes back into an item.
     *
     * @param data the stored bytes
     * @return the item, or empty if the bytes are absent or unreadable
     */
    public static Optional<ItemStack> deserialize(byte[] data) {
        if (data == null || data.length == 0) {
            return Optional.empty();
        }
        try {
            return Optional.of(ItemStack.deserializeBytes(data));
        } catch (Exception e) {
            return Optional.empty();
        }
    }

    /**
     * Derives a plain-text display name for an item: its custom name if set, otherwise a prettified
     * material name. Truncated to fit the {@code item_display} column.
     *
     * @param item the item
     * @return a display string, never blank
     */
    public static String displayName(ItemStack item) {
        ItemMeta meta = item.getItemMeta();
        if (meta != null && meta.hasDisplayName()) {
            Component name = meta.displayName();
            if (name != null) {
                String plain = PlainTextComponentSerializer.plainText().serialize(name);
                if (!plain.isBlank()) {
                    return truncate(plain);
                }
            }
        }
        return truncate(prettify(item.getType()));
    }

    private static String prettify(Material material) {
        return Arrays.stream(material.name().split("_"))
                .map(word -> word.isEmpty() ? word : Character.toUpperCase(word.charAt(0)) + word.substring(1).toLowerCase())
                .collect(Collectors.joining(" "));
    }

    private static String truncate(String value) {
        return value.length() > MAX_DISPLAY_LENGTH ? value.substring(0, MAX_DISPLAY_LENGTH) : value;
    }
}
