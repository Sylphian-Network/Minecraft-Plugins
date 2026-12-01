package net.sylphian.minecraft.quests.db.migrations;

import net.sylphian.minecraft.database.migrations.Migration;
import org.jdbi.v3.core.Handle;

/** Migration version 2: creates sylphian_quests_progress, per-objective counters for event-tracked objectives. */
public class Migration002CreateQuestProgress implements Migration {

    @Override
    public int version() {
        return 2;
    }

    @Override
    public String name() {
        return "CreateQuestProgress";
    }

    @Override
    public String description() {
        return "Create sylphian_quests_progress table";
    }

    @Override
    public void up(Handle handle) {
        handle.execute("""
            CREATE TABLE IF NOT EXISTS sylphian_quests_progress (
                player_uuid VARCHAR(36) NOT NULL,
                quest_id VARCHAR(64) NOT NULL,
                objective_id VARCHAR(128) NOT NULL,
                progress INT NOT NULL DEFAULT 0,
                PRIMARY KEY (player_uuid, quest_id, objective_id)
            )
        """);
    }

    @Override
    public void down(Handle handle) {
        handle.execute("DROP TABLE IF EXISTS sylphian_quests_progress");
    }
}
