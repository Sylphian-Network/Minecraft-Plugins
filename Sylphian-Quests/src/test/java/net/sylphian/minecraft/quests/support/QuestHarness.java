package net.sylphian.minecraft.quests.support;

import net.sylphian.minecraft.quests.api.ObjectiveServices;
import net.sylphian.minecraft.quests.config.QuestConfig;
import net.sylphian.minecraft.quests.db.migrations.Migration001CreateQuestActive;
import net.sylphian.minecraft.quests.db.migrations.Migration002CreateQuestProgress;
import net.sylphian.minecraft.quests.db.migrations.Migration003CreateQuestCompletions;
import net.sylphian.minecraft.quests.db.migrations.Migration004CreateQuestFlags;
import net.sylphian.minecraft.quests.db.migrations.Migration005CreatePendingRewards;
import net.sylphian.minecraft.quests.db.repositories.QuestRepository;
import net.sylphian.minecraft.quests.service.MainThreadExecutor;
import net.sylphian.minecraft.quests.service.ObjectiveEvaluator;
import net.sylphian.minecraft.quests.service.QuestService;
import net.sylphian.minecraft.quests.service.RewardService;
import org.bukkit.entity.Player;
import org.jdbi.v3.core.Jdbi;
import org.jdbi.v3.sqlobject.SqlObjectPlugin;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.AbstractExecutorService;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Wires a {@link QuestService} against real SQL (H2 in MariaDB mode) and headless
 * doubles for the main thread, the player lookup and the screen renderer.
 */
public final class QuestHarness {

    private final Map<UUID, Player> online = new ConcurrentHashMap<>();
    private final MainThreadQueue mainThread = new MainThreadQueue();
    private final RecordingScreens screens = new RecordingScreens();
    private final RecordingEvents events = new RecordingEvents();
    private final ControllableRepository repository;
    private final QuestService service;

    public QuestHarness(QuestConfig config) {
        this(config, new RewardService(quietLogger(), null, null, null));
    }

    public QuestHarness(QuestConfig config, RewardService rewards) {
        Jdbi jdbi = Jdbi.create("jdbc:h2:mem:" + UUID.randomUUID()
                        + ";MODE=MariaDB;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1")
                .installPlugin(new SqlObjectPlugin());
        jdbi.useHandle(handle -> {
            new Migration001CreateQuestActive().up(handle);
            new Migration002CreateQuestProgress().up(handle);
            new Migration003CreateQuestCompletions().up(handle);
            new Migration004CreateQuestFlags().up(handle);
            new Migration005CreatePendingRewards().up(handle);
        });
        this.repository = new ControllableRepository(new QuestRepository(jdbi, new DirectExecutorService()));
        this.service = new QuestService(mainThread, online::get, screens, events, quietLogger(),
                repository, new ObjectiveEvaluator(new ObjectiveServices(null)), rewards, config);
    }

    public QuestService service() {
        return service;
    }

    public RecordingScreens screens() {
        return screens;
    }

    public RecordingEvents events() {
        return events;
    }

    public ControllableRepository repository() {
        return repository;
    }

    public MainThreadQueue mainThread() {
        return mainThread;
    }

    /** Registers a player as online and loads their quest state into the cache. */
    public FakePlayer join(String name) {
        FakePlayer player = new FakePlayer(name);
        online.put(player.uuid(), player.player());
        service.seed(player.uuid());
        return player;
    }

    /** Registers a player as online without seeding, leaving their state uncached. */
    public FakePlayer connectWithoutSeeding(String name) {
        FakePlayer player = new FakePlayer(name);
        online.put(player.uuid(), player.player());
        return player;
    }

    /** Puts a player back online under the same uuid and reloads their state from the database. */
    public FakePlayer rejoin(FakePlayer player) {
        online.put(player.uuid(), player.player());
        service.seed(player.uuid());
        return player;
    }

    /** Drops a player from the online lookup without touching the service cache. */
    public void disconnect(FakePlayer player) {
        online.remove(player.uuid());
    }

    /** Drops a player from the lookup and evicts their cached state, as the quit listener does. */
    public void quit(FakePlayer player) {
        online.remove(player.uuid());
        service.forget(player.uuid());
    }

    private static Logger quietLogger() {
        Logger logger = Logger.getLogger("quest-harness-" + UUID.randomUUID());
        logger.setUseParentHandlers(false);
        logger.setLevel(Level.OFF);
        return logger;
    }

    /**
     * A main-thread executor that runs tasks inline by default, or queues them so a test
     * can control exactly when a scheduled callback lands.
     */
    public static final class MainThreadQueue implements MainThreadExecutor {

        private final Deque<Runnable> pending = new ArrayDeque<>();
        private boolean deferring;

        @Override
        public void run(Runnable task) {
            if (deferring) {
                pending.add(task);
            } else {
                task.run();
            }
        }

        /** Queues subsequent tasks instead of running them. */
        public void defer() {
            deferring = true;
        }

        /** Runs every queued task and returns to inline execution. */
        public void drain() {
            deferring = false;
            List<Runnable> tasks = new ArrayList<>(pending);
            pending.clear();
            tasks.forEach(Runnable::run);
        }

        /** Discards every queued task, as a shutdown mid-callback would. */
        public void discard() {
            deferring = false;
            pending.clear();
        }

        public int pending() {
            return pending.size();
        }
    }

    /** Runs tasks on the calling thread so futures complete synchronously. */
    public static final class DirectExecutorService extends AbstractExecutorService {
        @Override public void execute(Runnable command) { command.run(); }
        @Override public void shutdown() { }
        @Override public List<Runnable> shutdownNow() { return List.of(); }
        @Override public boolean isShutdown() { return false; }
        @Override public boolean isTerminated() { return false; }
        @Override public boolean awaitTermination(long timeout, TimeUnit unit) { return false; }
    }
}
