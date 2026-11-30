package net.sylphian.minecraft.auction.db.migrations;

import net.sylphian.minecraft.database.migrations.Migration;
import org.jdbi.v3.core.Handle;

/** Creates the global auction listings table. */
public class Migration001CreateAuctionListings implements Migration {

    @Override
    public int version() {
        return 1;
    }

    @Override
    public String name() {
        return "CreateAuctionListings";
    }

    @Override
    public String description() {
        return "Create sylphian_auction_listings table";
    }

    @Override
    public void up(Handle handle) {
        handle.execute("""
            CREATE TABLE IF NOT EXISTS sylphian_auction_listings (
                listing_id    VARCHAR(36)   NOT NULL,
                seller_uuid   VARCHAR(36)   NOT NULL,
                seller_name   VARCHAR(16)   NOT NULL,
                item_data     MEDIUMBLOB    NOT NULL,
                item_material VARCHAR(64)   NOT NULL,
                item_display  VARCHAR(255)  NOT NULL,
                quantity      INT           NOT NULL,
                price         DECIMAL(20,2) NOT NULL,
                status        VARCHAR(16)   NOT NULL,
                buyer_uuid    VARCHAR(36)   NULL,
                buyer_paid    BOOLEAN       NOT NULL DEFAULT FALSE,
                seller_paid   BOOLEAN       NOT NULL DEFAULT FALSE,
                locked_at     BIGINT        NULL,
                created_at    BIGINT        NOT NULL,
                expires_at    BIGINT        NOT NULL,
                PRIMARY KEY (listing_id)
            )
        """);
        handle.execute("CREATE INDEX IF NOT EXISTS idx_auction_listings_active ON sylphian_auction_listings (status, expires_at)");
        handle.execute("CREATE INDEX IF NOT EXISTS idx_auction_listings_seller ON sylphian_auction_listings (seller_uuid, status)");
        handle.execute("CREATE INDEX IF NOT EXISTS idx_auction_listings_material ON sylphian_auction_listings (status, item_material)");
    }

    @Override
    public void down(Handle handle) {
        handle.execute("DROP TABLE IF EXISTS sylphian_auction_listings");
    }
}
