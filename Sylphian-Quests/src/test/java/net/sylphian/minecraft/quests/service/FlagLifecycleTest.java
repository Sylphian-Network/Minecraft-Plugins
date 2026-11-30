package net.sylphian.minecraft.quests.service;

import net.sylphian.minecraft.quests.QuestFixtures;
import net.sylphian.minecraft.quests.bridge.EconomyAccess;
import net.sylphian.minecraft.quests.support.FakePlayer;
import net.sylphian.minecraft.quests.support.QuestHarness;
import net.sylphian.minecraft.quests.support.RecordingScreens;
import net.sylphian.minecraft.quests.support.TestObjectives;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Execution;
import org.junit.jupiter.api.parallel.ExecutionMode;

import java.math.BigDecimal;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;
import java.util.logging.Logger;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The choice-matter behaviour: flags written by a quest's lifecycle, objectives and rewards gated
 * on them, and quests gated on them through {@code requires}.
 *
 * <p>{@code QuestObjectiveRegistry} is static and process-wide, so these must not run beside
 * anything else that parses content.</p>
 */
@Execution(ExecutionMode.SAME_THREAD)
class FlagLifecycleTest {

    private static final String CONTENT = """
            flags:
              path:
                type: choice
                values: [mercy, wrath]
                written-by: quest
              bandits-slain:
                type: number
                written-by: quest
              briefed:
                type: boolean
                written-by: quest
            quests:
              choose:
                name: "Choose"
                giver-npc: elder
                set-flags-on-accept: { briefed: "true" }
                set-flags-on-complete: { path: mercy }
                objectives:
                  - { type: quota, token: parcel, amount: 1 }
              patrol:
                name: "Patrol"
                giver-npc: captain
                repeatable: true
                add-flags-on-complete: { bandits-slain: 2 }
                objectives:
                  - { type: quota, token: patrol, amount: 1 }
              branching:
                name: "Branching"
                giver-npc: sage
                objectives:
                  - { type: quota, token: always, amount: 1 }
                  - { type: quota, token: extra, amount: 1, if: "flag:path=wrath" }
              paid:
                name: "Paid"
                giver-npc: broker
                objectives:
                  - { type: quota, token: parcel, amount: 1 }
                set-flags-on-complete: { path: mercy }
                rewards:
                  - { type: currency, amount: 10 }
                  - { type: currency, amount: 100, if: "flag:path=mercy", if-label: "if you show mercy" }
                  - { type: currency, amount: 200, if: "flag:path=wrath", if-label: "if you take revenge" }
              gated:
                name: "Gated"
                giver-npc: warden
                requires: [ "flag:path=mercy" ]
                objectives:
                  - { type: quota, token: parcel, amount: 1 }
              cleanup:
                name: "Cleanup"
                giver-npc: quartermaster
                clear-flags-on-complete: [ briefed ]
                objectives:
                  - { type: quota, token: crate, amount: 1 }
            """;

    private QuestHarness harness;
    private QuestService service;
    private RecordingScreens screens;
    private FakePlayer player;

    @BeforeEach
    void setUp() {
        TestObjectives.register();
        harness = new QuestHarness(QuestFixtures.parse(CONTENT));
        service = harness.service();
        screens = harness.screens();
        player = harness.join("Mack");
    }

    @AfterEach
    void tearDown() {
        TestObjectives.unregister();
    }

    /** Accepts, satisfies and turns in a quest, leaving its reward summary as the last screen. */
    private void complete(String questId, String giver, String token) {
        service.startQuest(player.player(), questId);
        service.reportProgress(player.player(), "quota", token, 1);
        screens.clear();
        service.onGiverClicked(player.player(), giver);
        screens.click("Complete");
    }

    @Nested
    @DisplayName("lifecycle hooks")
    class Lifecycle {

        @Test
        void acceptingSetsItsFlags() {
            service.startQuest(player.player(), "choose");

            assertThat(service.flag(player.player(), "briefed")).isEqualTo("true");
        }

        @Test
        void abandoningLeavesFlagsAlreadySetByAcceptInPlace() {
            service.startQuest(player.player(), "choose");
            assertThat(service.flag(player.player(), "briefed")).isEqualTo("true");

            service.onGiverClicked(player.player(), "elder");
            screens.click("Abandon");
            screens.click("Abandon");

            assertThat(service.flag(player.player(), "briefed")).isEqualTo("true");
            assertThat(service.conditionHolds(player.player(), "quest-active:choose")).isFalse();
        }

        @Test
        void completingSetsItsFlags() {
            assertThat(service.flag(player.player(), "path")).isNull();

            complete("choose", "elder", "parcel");

            assertThat(service.flag(player.player(), "path")).isEqualTo("mercy");
        }

        @Test
        void completingClearsWhatItDeclares() {
            service.startQuest(player.player(), "choose");
            assertThat(service.flag(player.player(), "briefed")).isEqualTo("true");

            complete("cleanup", "quartermaster", "crate");

            assertThat(service.flag(player.player(), "briefed")).isNull();
        }

        @Test
        void aCounterAccumulatesAcrossRepeats() {
            complete("patrol", "captain", "patrol");
            assertThat(service.flag(player.player(), "bandits-slain")).isEqualTo("2");

            complete("patrol", "captain", "patrol");
            assertThat(service.flag(player.player(), "bandits-slain")).isEqualTo("4");
        }

        @Test
        void flagsSurviveARelogBecauseTheyAreWrittenWithTheCompletion() {
            complete("choose", "elder", "parcel");

            harness.quit(player);
            harness.rejoin(player);

            assertThat(service.flag(player.player(), "path")).isEqualTo("mercy");
        }
    }

    @Nested
    @DisplayName("gating")
    class Gating {

        @Test
        void aQuestGatedOnAFlagIsNotOfferedUntilItHolds() {
            assertThat(service.onGiverClicked(player.player(), "warden")).isFalse();

            complete("choose", "elder", "parcel");

            assertThat(service.onGiverClicked(player.player(), "warden")).isTrue();
            assertThat(screens.requireLast().buttonLabels()).contains("Accept");
        }

        @Test
        void aGatedOutObjectiveIsOmittedAndCountsAsSatisfied() {
            service.startQuest(player.player(), "branching");
            service.reportProgress(player.player(), "quota", "always", 1);

            screens.clear();
            service.onGiverClicked(player.player(), "sage");
            RecordingScreens.Screen screen = screens.requireLast();

            assertThat(screen.body()).noneMatch(line -> line.contains("extra"));
            assertThat(screen.buttonLabels()).contains("Complete");
        }

        @Test
        void aGatedInObjectiveIsShownAndMustBeMet() {
            service.setFlag(player.player(), "path", "wrath");
            service.startQuest(player.player(), "branching");
            service.reportProgress(player.player(), "quota", "always", 1);

            screens.clear();
            service.onGiverClicked(player.player(), "sage");

            assertThat(screens.requireLast().buttonLabels()).containsExactly("Abandon", "Close");
        }

        @Test
        void aGatedOutObjectiveIsNotAdvancedByProgress() {
            service.startQuest(player.player(), "branching");
            int writes = harness.repository().incrementCalls();

            service.reportProgress(player.player(), "quota", "extra", 1);

            assertThat(harness.repository().incrementCalls()).isEqualTo(writes);
        }
    }

    @Nested
    @DisplayName("conditional rewards")
    class ConditionalRewards {

        private final FakeEconomy economy = new FakeEconomy();

        private QuestHarness paidHarness;
        private FakePlayer earner;

        @BeforeEach
        void setUpRewards() {
            paidHarness = new QuestHarness(QuestFixtures.parse(CONTENT),
                    new RewardService(quietLogger(), null, economy, null));
            earner = paidHarness.join("Earner");
        }

        private void completePaid() {
            paidHarness.service().startQuest(earner.player(), "paid");
            paidHarness.service().reportProgress(earner.player(), "quota", "parcel", 1);
            paidHarness.screens().clear();
            paidHarness.service().onGiverClicked(earner.player(), "broker");
            paidHarness.screens().click("Complete");
        }

        @Test
        void theOfferPreviewsEveryRewardWithItsLabel() {
            paidHarness.service().onGiverClicked(earner.player(), "broker");
            RecordingScreens.Screen screen = paidHarness.screens().requireLast();

            assertThat(screen.bodyContains("+ 10 coins")).isTrue();
            assertThat(screen.bodyContains("+ 100 coins (if you show mercy)")).isTrue();
            assertThat(screen.bodyContains("+ 200 coins (if you take revenge)")).isTrue();
        }

        @Test
        void onlyTheBranchTheFlagSelectsIsPaid() {
            // 'paid' sets path=mercy on complete and gates its 100 on that value: the flags have
            // to land before the rewards are chosen, or that branch silently pays nothing
            completePaid();

            // 10 unconditional + 100 for the mercy branch; the wrath branch's 200 is not paid
            assertThat(economy.balance(earner.uuid())).isEqualByComparingTo("110");
        }

        @Test
        void theSummaryListsOnlyWhatWasActuallyGranted() {
            completePaid();

            RecordingScreens.Screen summary = paidHarness.screens().requireLast();
            assertThat(summary.bodyContains("+ 100 coins")).isTrue();
            assertThat(summary.bodyContains("+ 200 coins")).isFalse();
        }
    }

    private static Logger quietLogger() {
        Logger logger = Logger.getLogger("flag-lifecycle-" + UUID.randomUUID());
        logger.setUseParentHandlers(false);
        logger.setLevel(Level.OFF);
        return logger;
    }

    /** Records deposits so a currency reward can be asserted without Sylphian-Economy. */
    private static final class FakeEconomy implements EconomyAccess {

        private final Map<UUID, BigDecimal> balances = new ConcurrentHashMap<>();

        @Override
        public CompletableFuture<Void> deposit(UUID player, BigDecimal amount) {
            balances.merge(player, amount, BigDecimal::add);
            return CompletableFuture.completedFuture(null);
        }

        BigDecimal balance(UUID player) {
            return balances.getOrDefault(player, BigDecimal.ZERO);
        }
    }

    @Nested
    @DisplayName("admin reset")
    class Reset {

        @Test
        void clearsTheFlagsTheQuestWrites() {
            complete("choose", "elder", "parcel");
            assertThat(service.flag(player.player(), "path")).isEqualTo("mercy");

            service.reset(player.uuid(), "choose").join();

            assertThat(service.flag(player.player(), "path")).isNull();
            assertThat(service.flag(player.player(), "briefed")).isNull();
        }

        @Test
        void leavesFlagsOtherQuestsWriteAlone() {
            complete("patrol", "captain", "patrol");
            complete("choose", "elder", "parcel");

            service.reset(player.uuid(), "choose").join();

            assertThat(service.flag(player.player(), "bandits-slain")).isEqualTo("2");
        }

        @Test
        void letsTheChoiceBeMadeAgain() {
            complete("choose", "elder", "parcel");
            service.reset(player.uuid(), "choose").join();

            screens.clear();
            service.onGiverClicked(player.player(), "elder");

            assertThat(screens.requireLast().buttonLabels()).contains("Accept");
        }
    }
}
