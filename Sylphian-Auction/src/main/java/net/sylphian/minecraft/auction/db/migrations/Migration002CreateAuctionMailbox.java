package net.sylphian.minecraft.auction.db.migrations;

import net.sylphian.minecraft.database.migrations.Migration;
import org.jdbi.v3.core.Handle;

/** Creates the per-player collection box (mailbox) table. */
public class Migration002CreateAuctionMailbox implements Migration {

    @Override
    public int version() {
        return 2;
    }

    @Override
    public String name() {
        return "CreateAuctionMailbox";
    }

    @Override
    public String description() {
        return "Create sylphian_auction_mailbox table";
    }

    @Override
    public void up(Handle handle) {
        handle.execute("""
            CREATE TABLE IF NOT EXISTS sylphian_auction_mailbox (
                mail_id        VARCHAR(36)  NOT NULL,
                owner_uuid     VARCHAR(36)  NOT NULL,
                item_data      MEDIUMBLOB   NOT NULL,
                reason         VARCHAR(16)  NOT NULL,
                source_listing VARCHAR(36)  NULL,
                created_at     BIGINT       NOT NULL,
                PRIMARY KEY (mail_id),
                UNIQUE (source_listing, reason)
            )
        """);
        handle.execute("CREATE INDEX IF NOT EXISTS idx_auction_mailbox_owner ON sylphian_auction_mailbox (owner_uuid)");
    }

    @Override
    public void down(Handle handle) {
        handle.execute("DROP TABLE IF EXISTS sylphian_auction_mailbox");
    }
}
