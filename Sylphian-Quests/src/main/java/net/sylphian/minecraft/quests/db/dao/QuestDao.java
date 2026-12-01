package net.sylphian.minecraft.quests.db.dao;

import org.jdbi.v3.sqlobject.config.RegisterConstructorMapper;
import org.jdbi.v3.sqlobject.customizer.Bind;
import org.jdbi.v3.sqlobject.statement.SqlQuery;
import org.jdbi.v3.sqlobject.statement.SqlUpdate;

import java.util.List;
import java.util.Optional;

/**
 * Data Access Object for the sylphian_quests_active / _progress / _completions /
 * _flags / _pending_rewards tables. Uses JDBI SQL Objects to map SQL queries to Java methods.
 */
@RegisterConstructorMapper(QuestDao.ActiveRow.class)
@RegisterConstructorMapper(QuestDao.ProgressRow.class)
@RegisterConstructorMapper(QuestDao.CompletionRow.class)
@RegisterConstructorMapper(QuestDao.FlagRow.class)
@RegisterConstructorMapper(QuestDao.PendingRewardRow.class)
public interface QuestDao {

    @SqlQuery("SELECT * FROM sylphian_quests_active WHERE player_uuid = :uuid")
    List<ActiveRow> findActive(@Bind("uuid") String uuid);

    @SqlUpdate("""
            INSERT INTO sylphian_quests_active (player_uuid, quest_id, started_at)
            VALUES (:uuid, :questId, :now)
            ON DUPLICATE KEY UPDATE started_at = :now
            """)
    void insertActive(@Bind("uuid") String uuid, @Bind("questId") String questId, @Bind("now") long now);

    @SqlUpdate("DELETE FROM sylphian_quests_active WHERE player_uuid = :uuid AND quest_id = :questId")
    void deleteActive(@Bind("uuid") String uuid, @Bind("questId") String questId);

    @SqlQuery("SELECT * FROM sylphian_quests_progress WHERE player_uuid = :uuid")
    List<ProgressRow> findProgress(@Bind("uuid") String uuid);

    @SqlUpdate("""
            INSERT INTO sylphian_quests_progress (player_uuid, quest_id, objective_id, progress)
            VALUES (:uuid, :questId, :objectiveId, :value)
            ON DUPLICATE KEY UPDATE progress = :value
            """)
    void setProgress(@Bind("uuid") String uuid, @Bind("questId") String questId,
                     @Bind("objectiveId") String objectiveId, @Bind("value") int value);

    @SqlUpdate("""
            INSERT INTO sylphian_quests_progress (player_uuid, quest_id, objective_id, progress)
            VALUES (:uuid, :questId, :objectiveId, :delta)
            ON DUPLICATE KEY UPDATE progress = progress + :delta
            """)
    void incrementProgress(@Bind("uuid") String uuid, @Bind("questId") String questId,
                           @Bind("objectiveId") String objectiveId, @Bind("delta") int delta);

    @SqlUpdate("DELETE FROM sylphian_quests_progress WHERE player_uuid = :uuid AND quest_id = :questId")
    void deleteProgress(@Bind("uuid") String uuid, @Bind("questId") String questId);

    @SqlQuery("SELECT * FROM sylphian_quests_completions WHERE player_uuid = :uuid")
    List<CompletionRow> findCompletions(@Bind("uuid") String uuid);

    @SqlUpdate("""
            INSERT INTO sylphian_quests_completions (player_uuid, quest_id, completed_at, times_completed)
            VALUES (:uuid, :questId, :now, 1)
            ON DUPLICATE KEY UPDATE completed_at = :now, times_completed = times_completed + 1
            """)
    void upsertCompletion(@Bind("uuid") String uuid, @Bind("questId") String questId, @Bind("now") long now);

    @SqlUpdate("DELETE FROM sylphian_quests_completions WHERE player_uuid = :uuid AND quest_id = :questId")
    void deleteCompletion(@Bind("uuid") String uuid, @Bind("questId") String questId);

    @SqlQuery("SELECT * FROM sylphian_quests_flags WHERE player_uuid = :uuid")
    List<FlagRow> findFlags(@Bind("uuid") String uuid);

    @SqlQuery("SELECT flag_value FROM sylphian_quests_flags WHERE player_uuid = :uuid AND flag_key = :key")
    Optional<String> findFlag(@Bind("uuid") String uuid, @Bind("key") String key);

    @SqlUpdate("""
            INSERT INTO sylphian_quests_flags (player_uuid, flag_key, flag_value)
            VALUES (:uuid, :key, :value)
            ON DUPLICATE KEY UPDATE flag_value = :value
            """)
    void upsertFlag(@Bind("uuid") String uuid, @Bind("key") String key, @Bind("value") String value);

    @SqlUpdate("DELETE FROM sylphian_quests_flags WHERE player_uuid = :uuid AND flag_key = :key")
    void deleteFlag(@Bind("uuid") String uuid, @Bind("key") String key);

    @SqlQuery("SELECT * FROM sylphian_quests_pending_rewards WHERE player_uuid = :uuid ORDER BY queued_at")
    List<PendingRewardRow> findPendingRewards(@Bind("uuid") String uuid);

    @SqlUpdate("""
            INSERT INTO sylphian_quests_pending_rewards (delivery_id, player_uuid, quest_id, queued_at)
            VALUES (:deliveryId, :uuid, :questId, :now)
            """)
    void insertPendingReward(@Bind("deliveryId") String deliveryId, @Bind("uuid") String uuid,
                             @Bind("questId") String questId, @Bind("now") long now);

    @SqlUpdate("DELETE FROM sylphian_quests_pending_rewards WHERE delivery_id = :deliveryId")
    void deletePendingReward(@Bind("deliveryId") String deliveryId);

    @SqlUpdate("DELETE FROM sylphian_quests_pending_rewards WHERE player_uuid = :uuid AND quest_id = :questId")
    void deletePendingRewards(@Bind("uuid") String uuid, @Bind("questId") String questId);

    record ActiveRow(String playerUuid, String questId, long startedAt) {}

    record ProgressRow(String playerUuid, String questId, String objectiveId, int progress) {}

    record CompletionRow(String playerUuid, String questId, long completedAt, int timesCompleted) {}

    record FlagRow(String playerUuid, String flagKey, String flagValue) {}

    record PendingRewardRow(String deliveryId, String playerUuid, String questId, long queuedAt) {}
}
