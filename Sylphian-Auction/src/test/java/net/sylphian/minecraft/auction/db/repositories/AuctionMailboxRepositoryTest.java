package net.sylphian.minecraft.auction.db.repositories;

import net.sylphian.minecraft.auction.db.migrations.Migration002CreateAuctionMailbox;
import net.sylphian.minecraft.auction.db.models.MailboxEntry;
import net.sylphian.minecraft.auction.model.MailReason;
import org.jdbi.v3.core.Jdbi;
import org.jdbi.v3.sqlobject.SqlObjectPlugin;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.AbstractExecutorService;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/** Exercises the mailbox SQL (idempotent insert, atomic delete) against H2 in MariaDB mode. */
class AuctionMailboxRepositoryTest {

    private final UUID owner = UUID.randomUUID();
    private final UUID other = UUID.randomUUID();
    private final byte[] item = {1, 2, 3, 4};

    private AuctionMailboxRepository repository;

    @BeforeEach
    void setUp() {
        Jdbi jdbi = Jdbi.create("jdbc:h2:mem:" + UUID.randomUUID() + ";MODE=MariaDB;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1")
                .installPlugin(new SqlObjectPlugin());
        jdbi.useHandle(handle -> new Migration002CreateAuctionMailbox().up(handle));
        repository = new AuctionMailboxRepository(jdbi, new DirectExecutorService());
    }

    @Test
    void insertAndFindByOwner() {
        UUID source = UUID.randomUUID();
        repository.insert(owner, item, MailReason.PURCHASED, source).join();

        List<MailboxEntry> entries = repository.findByOwner(owner).join();
        assertThat(entries).hasSize(1);
        assertThat(entries.getFirst().itemData()).containsExactly(item);
        assertThat(entries.getFirst().reason()).isEqualTo(MailReason.PURCHASED);
        assertThat(entries.getFirst().sourceListing()).isEqualTo(source);
    }

    @Test
    void insertIsIdempotentOnSourceAndReason() {
        UUID source = UUID.randomUUID();
        repository.insert(owner, item, MailReason.PURCHASED, source).join();
        repository.insert(owner, item, MailReason.PURCHASED, source).join();

        assertThat(repository.findByOwner(owner).join()).hasSize(1);
    }

    @Test
    void sameSourceDifferentReasonsCoexist() {
        UUID source = UUID.randomUUID();
        repository.insert(owner, item, MailReason.PURCHASED, source).join();
        repository.insert(owner, item, MailReason.RETURNED, source).join();

        assertThat(repository.findByOwner(owner).join()).hasSize(2);
    }

    @Test
    void nullSourceAllowsMultipleRows() {
        repository.insert(owner, item, MailReason.RETURNED, null).join();
        repository.insert(owner, item, MailReason.RETURNED, null).join();

        assertThat(repository.findByOwner(owner).join()).hasSize(2);
    }

    @Test
    void deleteIsAtomicAndSingleUse() {
        repository.insert(owner, item, MailReason.PURCHASED, UUID.randomUUID()).join();
        UUID mailId = repository.findByOwner(owner).join().getFirst().mailId();

        assertThat(repository.delete(mailId, owner).join()).isTrue();
        assertThat(repository.delete(mailId, owner).join()).isFalse();
        assertThat(repository.findById(mailId).join()).isEmpty();
    }

    @Test
    void deleteRejectsWrongOwner() {
        repository.insert(owner, item, MailReason.PURCHASED, UUID.randomUUID()).join();
        UUID mailId = repository.findByOwner(owner).join().getFirst().mailId();

        assertThat(repository.delete(mailId, other).join()).isFalse();
        assertThat(repository.findById(mailId).join()).isPresent();
    }

    /** Runs tasks on the calling thread so futures complete synchronously. */
    private static final class DirectExecutorService extends AbstractExecutorService {
        @Override public void execute(Runnable command) { command.run(); }
        @Override public void shutdown() { }
        @Override public List<Runnable> shutdownNow() { return List.of(); }
        @Override public boolean isShutdown() { return false; }
        @Override public boolean isTerminated() { return false; }
        @Override public boolean awaitTermination(long timeout, TimeUnit unit) { return false; }
    }
}
