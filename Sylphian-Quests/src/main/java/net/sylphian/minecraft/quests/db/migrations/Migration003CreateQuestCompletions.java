package net.sylphian.minecraft.quests.db.migrations;

import net.sylphian.minecraft.database.migrations.Migration;
import org.jdbi.v3.core.Handle;

/** Migration version 3: creates sylphian_quests_completions, the completion log driving chains and repeatability. */
public class Migration003CreateQuestCompletions implements Migration {

    @Override
    public int version() {
        return 3;
    }

    @Override
    public String name() {
        return "CreateQuestCompletions";
    }

    @Override
    public String description() {
        return "Create sylphian_quests_completions table";
    }

    @Override
    public void up(Handle handle) {
        handle.execute("""
            CREATE TABLE IF NOT EXISTS sylphian_quests_completions (
                player_uuid VARCHAR(36) NOT NULL,
                quest_id VARCHAR(64) NOT NULL,
                completed_at BIGINT NOT NULL,
                times_completed INT NOT NULL DEFAULT 1,
                PRIMARY KEY (player_uuid, quest_id)
            )
        """);
    }

    @Override
    public void down(Handle handle) {
        handle.execute("DROP TABLE IF EXISTS sylphian_quests_completions");
    }
}
