package net.sylphian.minecraft.auction.gui;

import net.sylphian.minecraft.auction.db.models.MailboxEntry;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.jspecify.annotations.Nullable;

import java.util.List;

/** Holder for the collection-box GUI, carrying the mailbox entries shown. */
public class CollectionHolder implements InventoryHolder {

    private final CollectionMenu menu;
    private final List<MailboxEntry> entries;

    public CollectionHolder(CollectionMenu menu, List<MailboxEntry> entries) {
        this.menu = menu;
        this.entries = entries;
    }

    public CollectionMenu getMenu() {
        return menu;
    }

    public List<MailboxEntry> getEntries() {
        return entries;
    }

    @Override
    @SuppressWarnings("NullableProblems")
    public @Nullable Inventory getInventory() {
        return null;
    }
}
