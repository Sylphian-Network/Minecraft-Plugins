package net.sylphian.minecraft.auction.db.repositories;

import net.sylphian.minecraft.auction.db.api.IAuctionMailboxRepository;
import net.sylphian.minecraft.auction.db.dao.AuctionMailboxDao;
import net.sylphian.minecraft.auction.db.models.MailboxEntry;
import net.sylphian.minecraft.auction.model.MailReason;
import org.jdbi.v3.core.Jdbi;
import org.jspecify.annotations.Nullable;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;

/** JDBI-backed async implementation of {@link IAuctionMailboxRepository}. */
public class AuctionMailboxRepository implements IAuctionMailboxRepository {

    private final Jdbi jdbi;
    private final ExecutorService executor;

    public AuctionMailboxRepository(Jdbi jdbi, ExecutorService executor) {
        this.jdbi = jdbi;
        this.executor = executor;
    }

    @Override
    public CompletableFuture<Void> insert(UUID owner, byte[] itemData, MailReason reason, @Nullable UUID sourceListing) {
        String mailId = UUID.randomUUID().toString();
        String source = sourceListing == null ? null : sourceListing.toString();
        long now = Instant.now().getEpochSecond();
        return CompletableFuture.runAsync(() ->
                jdbi.useExtension(AuctionMailboxDao.class, dao ->
                        dao.insert(mailId, owner.toString(), itemData, reason.name(), source, now)), executor);
    }

    @Override
    public CompletableFuture<List<MailboxEntry>> findByOwner(UUID owner) {
        return CompletableFuture.supplyAsync(() ->
                jdbi.withExtension(AuctionMailboxDao.class, dao ->
                        dao.findByOwner(owner.toString()).stream().map(AuctionMailboxRepository::toModel).toList()), executor);
    }

    @Override
    public CompletableFuture<Optional<MailboxEntry>> findById(UUID mailId) {
        return CompletableFuture.supplyAsync(() ->
                jdbi.withExtension(AuctionMailboxDao.class, dao ->
                        dao.findById(mailId.toString()).map(AuctionMailboxRepository::toModel)), executor);
    }

    @Override
    public CompletableFuture<Boolean> delete(UUID mailId, UUID owner) {
        return CompletableFuture.supplyAsync(() ->
                jdbi.withExtension(AuctionMailboxDao.class, dao -> dao.delete(mailId.toString(), owner.toString()) == 1), executor);
    }

    private static MailboxEntry toModel(AuctionMailboxDao.MailRow row) {
        return new MailboxEntry(
                UUID.fromString(row.mailId()),
                UUID.fromString(row.ownerUuid()),
                row.itemData(),
                MailReason.valueOf(row.reason()),
                row.sourceListing() == null ? null : UUID.fromString(row.sourceListing()),
                row.createdAt());
    }
}
