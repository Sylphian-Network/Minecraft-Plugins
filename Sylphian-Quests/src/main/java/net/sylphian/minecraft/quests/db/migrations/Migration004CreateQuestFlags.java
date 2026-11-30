package net.sylphian.minecraft.quests.db.migrations;

import net.sylphian.minecraft.database.migrations.Migration;
import org.jdbi.v3.core.Handle;

/** Migration version 4: creates sylphian_quests_flags, per-player story flags set by dialogue and quests. */
public class Migration004CreateQuestFlags implements Migration {

    @Override
    public int version() {
        return 4;
    }

    @Override
    public String name() {
        return "CreateQuestFlags";
    }

    @Override
    public String description() {
        return "Create sylphian_quests_flags table";
    }

    @Override
    public void up(Handle handle) {
        handle.execute("""
            CREATE TABLE IF NOT EXISTS sylphian_quests_flags (
                player_uuid VARCHAR(36) NOT NULL,
                flag_key VARCHAR(128) NOT NULL,
                flag_value VARCHAR(255) NOT NULL,
                PRIMARY KEY (player_uuid, flag_key)
            )
        """);
    }

    @Override
    public void down(Handle handle) {
        handle.execute("DROP TABLE IF EXISTS sylphian_quests_flags");
    }
}
