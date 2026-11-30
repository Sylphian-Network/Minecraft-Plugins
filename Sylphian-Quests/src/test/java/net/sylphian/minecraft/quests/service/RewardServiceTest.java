package net.sylphian.minecraft.quests.service;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.sylphian.minecraft.quests.QuestFixtures;
import net.sylphian.minecraft.quests.bridge.EconomyAccess;
import net.sylphian.minecraft.quests.bridge.ItemsAccess;
import net.sylphian.minecraft.quests.bridge.SkillsAccess;
import net.sylphian.minecraft.quests.config.QuestDefinition;
import net.sylphian.minecraft.quests.config.QuestReward;
import net.sylphian.minecraft.quests.config.QuestRewardEntry;
import net.sylphian.minecraft.quests.support.FakePlayer;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;
import java.util.logging.Logger;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Covers reward granting with each soft dependency present and absent.
 *
 * <p>Item delivery itself is not exercised: building an {@link ItemStack} needs a live
 * item factory. The reachable branches (no Items plugin, unknown item id) are covered.</p>
 */
class RewardServiceTest {

    private static final PlainTextComponentSerializer PLAIN = PlainTextComponentSerializer.plainText();

    private static final String CONTENT = """
            quests:
              paid:
                giver-npc: elder
                objectives:
                  - { type: reach, dimension: rift1 }
                rewards:
                  - { type: currency, amount: 120 }
                  - { type: skill-xp, skill: mining, amount: 80 }
              itemised:
                giver-npc: elder
                objectives:
                  - { type: reach, dimension: rift1 }
                rewards:
                  - { type: item, id: "sylphian-mining:iron_ore_chunk", amount: 3 }
              fractional:
                giver-npc: elder
                objectives:
                  - { type: reach, dimension: rift1 }
                rewards:
                  - { type: currency, amount: 12.34 }
              trailing-zero:
                giver-npc: elder
                objectives:
                  - { type: reach, dimension: rift1 }
                rewards:
                  - { type: currency, amount: 250.00 }
              worthless:
                giver-npc: elder
                objectives:
                  - { type: reach, dimension: rift1 }
                rewards:
                  - { type: currency, amount: 0 }
                  - { type: currency, amount: -50 }
                  - { type: currency, amount: "not-a-number" }
              nothing:
                giver-npc: elder
                objectives:
                  - { type: reach, dimension: rift1 }
                rewards: []
              tag-like-skill:
                giver-npc: elder
                objectives:
                  - { type: reach, dimension: rift1 }
                rewards:
                  - { type: skill-xp, skill: "<red>mining", amount: 10 }
            """;

    private final Player player = new FakePlayer("Mack").player();
    private final FakeEconomy economy = new FakeEconomy();
    private final FakeSkills skills = new FakeSkills();

    private static QuestDefinition quest(String id) {
        return QuestFixtures.parse(CONTENT).quests().get(id);
    }

    private static QuestReward.CurrencyReward currencyOf(String questId) {
        return quest(questId).rewards().stream()
                .map(QuestRewardEntry::reward)
                .filter(QuestReward.CurrencyReward.class::isInstance)
                .map(QuestReward.CurrencyReward.class::cast)
                .findFirst()
                .orElseThrow();
    }

    private static Logger quietLogger() {
        Logger logger = Logger.getLogger("reward-test-" + UUID.randomUUID());
        logger.setUseParentHandlers(false);
        logger.setLevel(Level.OFF);
        return logger;
    }

    /** Grants every reward a quest declares, i.e. with no condition gating applied. */
    private RewardService.Granted grantAll(RewardService rewards, QuestDefinition quest) {
        return rewards.grant(player, quest, quest.rewards());
    }

    private List<String> plain(List<Component> summary) {
        return summary.stream().map(PLAIN::serialize).toList();
    }

    @Test
    void currencyAndSkillXpAreGrantedAndSummarised() {
        RewardService rewards = new RewardService(quietLogger(), null, economy, skills);

        List<Component> summary = grantAll(rewards, quest("paid")).summary();

        assertThat(economy.balance(player.getUniqueId())).isEqualByComparingTo("120");
        assertThat(skills.awarded()).containsExactly("mining=80");
        assertThat(plain(summary)).containsExactly("+ 120 coins", "+ 80 mining XP");
    }

    @Test
    void aSkillIdThatLooksLikeAMiniMessageTagRendersAsLiteralText() {
        RewardService rewards = new RewardService(quietLogger(), null, economy, skills);

        List<Component> summary = grantAll(rewards, quest("tag-like-skill")).summary();

        assertThat(plain(summary)).containsExactly("+ 10 <red>mining XP");
    }

    @Test
    void aFractionalCurrencyRewardKeepsItsDecimalPlaces() {
        RewardService rewards = new RewardService(quietLogger(), null, economy, skills);

        List<Component> summary = grantAll(rewards, quest("fractional")).summary();

        assertThat(economy.balance(player.getUniqueId())).isEqualByComparingTo("12.34");
        assertThat(plain(summary)).containsExactly("+ 12.34 coins");
    }

    @Test
    void anExplicitTrailingZeroIsNormalisedAway() {
        RewardService rewards = new RewardService(quietLogger(), null, economy, skills);

        List<Component> summary = grantAll(rewards, quest("trailing-zero")).summary();

        assertThat(economy.balance(player.getUniqueId())).isEqualByComparingTo("250");
        assertThat(plain(summary)).containsExactly("+ 250 coins");
    }

    @Test
    void anAbsentEconomySkipsTheCurrencyRewardWithoutFailingTheTurnIn() {
        RewardService rewards = new RewardService(quietLogger(), null, null, skills);

        List<Component> summary = grantAll(rewards, quest("paid")).summary();

        assertThat(plain(summary)).containsExactly("+ 80 mining XP");
        assertThat(skills.awarded()).containsExactly("mining=80");
    }

    @Test
    void anAbsentSkillsPluginSkipsTheXpRewardWithoutFailingTheTurnIn() {
        RewardService rewards = new RewardService(quietLogger(), null, economy, null);

        List<Component> summary = grantAll(rewards, quest("paid")).summary();

        assertThat(plain(summary)).containsExactly("+ 120 coins");
    }

    @Test
    void everyRewardIsSkippedWhenNoSoftDependencyIsInstalled() {
        RewardService rewards = new RewardService(quietLogger(), null, null, null);

        assertThat(grantAll(rewards, quest("paid")).summary()).isEmpty();
        assertThat(grantAll(rewards, quest("itemised")).summary()).isEmpty();
    }

    @Test
    void anItemRewardIsSkippedWhenItemsIsAbsent() {
        RewardService rewards = new RewardService(quietLogger(), null, economy, skills);

        assertThat(grantAll(rewards, quest("itemised")).summary()).isEmpty();
    }

    @Test
    void anUnknownItemIdIsSkippedRatherThanThrowing() {
        RewardService rewards = new RewardService(quietLogger(), new EmptyItems(), economy, skills);

        assertThat(grantAll(rewards, quest("itemised")).summary()).isEmpty();
    }

    @Test
    void equivalentCurrencyNotationsParseToTheSameCanonicalAmount() {
        QuestReward.CurrencyReward whole = currencyOf("trailing-zero");
        QuestReward.CurrencyReward plain = currencyOf("paid");

        // stripTrailingZeros alone would leave 250.00 as 2.5E+2, which prints wrong via toString
        assertThat(whole.amount().toString()).isEqualTo("250");
        assertThat(whole.amount().scale()).isZero();
        assertThat(plain.amount().toString()).isEqualTo("120");
        assertThat(whole).isEqualTo(new QuestReward.CurrencyReward(new BigDecimal("250")));
    }

    @Test
    void zeroNegativeAndNonNumericCurrencyAmountsAreSkippedAtParseTime() {
        RewardService rewards = new RewardService(quietLogger(), null, economy, skills);

        assertThat(quest("worthless").rewards()).isEmpty();
        assertThat(grantAll(rewards, quest("worthless")).summary()).isEmpty();
        assertThat(economy.balance(player.getUniqueId())).isEqualByComparingTo("0");
    }

    @Test
    void aGrantSettlesOnceEveryDepositHasLanded() {
        RewardService rewards = new RewardService(quietLogger(), null, economy, skills);

        assertThat(grantAll(rewards, quest("paid")).settled()).isCompleted();
        assertThat(grantAll(rewards, quest("nothing")).settled()).isCompleted();
    }

    @Test
    void aDepositThatNeverLandsLeavesTheGrantUnsettled() {
        economy.fail();
        RewardService rewards = new RewardService(quietLogger(), null, economy, skills);

        RewardService.Granted granted = grantAll(rewards, quest("paid"));

        assertThat(granted.settled()).isCompletedExceptionally();
        assertThat(plain(granted.summary())).contains("+ 120 coins");
    }

    /** An items bridge that knows no ids, standing in for a stale item reference in config. */
    private static final class EmptyItems implements ItemsAccess {
        @Override public Optional<ItemStack> item(String id) { return Optional.empty(); }
        @Override public boolean exists(String id) { return false; }
    }

    private static final class FakeEconomy implements EconomyAccess {
        private final Map<UUID, BigDecimal> balances = new ConcurrentHashMap<>();
        private boolean failing;

        BigDecimal balance(UUID uuid) {
            return balances.getOrDefault(uuid, BigDecimal.ZERO);
        }

        /** Makes every later deposit fail, as an economy database outage would. */
        void fail() {
            failing = true;
        }

        @Override
        public CompletableFuture<Void> deposit(UUID uuid, BigDecimal amount) {
            if (failing) return CompletableFuture.failedFuture(new IllegalStateException("economy unavailable"));
            balances.merge(uuid, amount, BigDecimal::add);
            return CompletableFuture.completedFuture(null);
        }
    }

    private static final class FakeSkills implements SkillsAccess {
        private final List<String> awarded = new ArrayList<>();

        List<String> awarded() {
            return List.copyOf(awarded);
        }

        @Override public int level(UUID uuid, String skillId) { return 0; }
        @Override public void awardXp(Player p, String skillId, long amount) { awarded.add(skillId + "=" + amount); }
    }
}


