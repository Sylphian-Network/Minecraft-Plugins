package net.sylphian.minecraft.quests.db.migrations;

import net.sylphian.minecraft.database.migrations.Migration;
import org.jdbi.v3.core.Handle;

/** Migration version 5: creates sylphian_quests_pending_rewards, the queue of completions whose rewards are still owed. */
public class Migration005CreatePendingRewards implements Migration {

    @Override
    public int version() {
        return 5;
    }

    @Override
    public String name() {
        return "CreatePendingRewards";
    }

    @Override
    public String description() {
        return "Create sylphian_quests_pending_rewards table";
    }

    @Override
    public void up(Handle handle) {
        handle.execute("""
            CREATE TABLE IF NOT EXISTS sylphian_quests_pending_rewards (
                delivery_id VARCHAR(36) NOT NULL,
                player_uuid VARCHAR(36) NOT NULL,
                quest_id    VARCHAR(64) NOT NULL,
                queued_at   BIGINT      NOT NULL,
                PRIMARY KEY (delivery_id)
            )
        """);
        handle.execute("CREATE INDEX IF NOT EXISTS idx_quests_pending_rewards_player "
                + "ON sylphian_quests_pending_rewards (player_uuid)");
    }

    @Override
    public void down(Handle handle) {
        handle.execute("DROP TABLE IF EXISTS sylphian_quests_pending_rewards");
    }
}
