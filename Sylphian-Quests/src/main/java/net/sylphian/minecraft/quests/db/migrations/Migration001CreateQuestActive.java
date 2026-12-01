package net.sylphian.minecraft.quests.db.migrations;

import net.sylphian.minecraft.database.migrations.Migration;
import org.jdbi.v3.core.Handle;

/** Migration version 1: creates sylphian_quests_active, the set of quests a player has accepted. */
public class Migration001CreateQuestActive implements Migration {

    @Override
    public int version() {
        return 1;
    }

    @Override
    public String name() {
        return "CreateQuestActive";
    }

    @Override
    public String description() {
        return "Create sylphian_quests_active table";
    }

    @Override
    public void up(Handle handle) {
        handle.execute("""
            CREATE TABLE IF NOT EXISTS sylphian_quests_active (
                player_uuid VARCHAR(36) NOT NULL,
                quest_id VARCHAR(64) NOT NULL,
                started_at BIGINT NOT NULL,
                PRIMARY KEY (player_uuid, quest_id)
            )
        """);
    }

    @Override
    public void down(Handle handle) {
        handle.execute("DROP TABLE IF EXISTS sylphian_quests_active");
    }
}
