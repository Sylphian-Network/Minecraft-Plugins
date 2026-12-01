package net.sylphian.minecraft.quests.service;

import net.sylphian.minecraft.quests.QuestFixtures;
import net.sylphian.minecraft.quests.bridge.EconomyAccess;
import net.sylphian.minecraft.quests.config.QuestConfig;
import net.sylphian.minecraft.quests.event.QuestAcceptedEvent;
import net.sylphian.minecraft.quests.event.QuestCompletedEvent;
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
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Level;
import java.util.logging.Logger;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Exercises the accept / progress / turn-in flows against real SQL, with the main thread,
 * the player lookup and the screen renderer replaced by headless doubles.
 *
 * <p>Objective kinds come from {@link TestObjectives} rather than the built-ins: {@code kill}
 * needs Bukkit's entity registry and {@code collect} needs a live item factory, neither of
 * which exists headless. {@code reach} is used directly where a dimension matters.</p>
 *
 * <p>{@code QuestObjectiveRegistry} is static and process-wide, so these must not run beside
 * anything else that parses content.</p>
 */
@Execution(ExecutionMode.SAME_THREAD)
class QuestServiceTest {

    private static final String CONTENT = """
            quests:
              gather-ore:
                name: "Ore for the Forge"
                description: "Mine iron."
                giver-npc: elder
                objectives:
                  - { type: quota, token: ore, amount: 3 }
                rewards: []
              two-step:
                name: "Two Step"
                giver-npc: elder
                requires: [gather-ore]
                objectives:
                  - { type: quota, token: ore, amount: 2, id: "wave-1" }
                  - { type: quota, token: ore, amount: 4, id: "wave-2" }
              inspect:
                name: "Inspect"
                giver-npc: sage
                objectives:
                  - { type: toggle, key: inspected }
              repeatable-patrol:
                name: "Patrol"
                giver-npc: captain
                repeatable: true
                cooldown-seconds: 3600
                objectives:
                  - { type: quota, token: patrol, amount: 1 }
              paid-errand:
                name: "Paid Errand"
                giver-npc: quartermaster
                objectives:
                  - { type: quota, token: parcel, amount: 1 }
                rewards:
                  - { type: currency, amount: 120 }
                  - { type: currency, amount: 12.34 }
                  - { type: skill-xp, skill: mining, amount: 80 }
              double-hand-in:
                name: "Double Hand-in"
                giver-npc: broker
                objectives:
                  - { type: quota, token: parcel, amount: 1, id: "first" }
                  - { type: quota, token: seal, amount: 1, id: "second" }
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

    private void acceptGatherOre() {
        service.onGiverClicked(player.player(), "elder");
        screens.click("Accept");
        screens.clear();
    }

    @Nested
    @DisplayName("accepting")
    class Accepting {

        @Test
        void clickingAGiverOffersTheFirstAvailableQuest() {
            boolean handled = service.onGiverClicked(player.player(), "elder");

            assertThat(handled).isTrue();
            RecordingScreens.Screen screen = screens.requireLast();
            assertThat(screen.title()).isEqualTo("Ore for the Forge");
            assertThat(screen.buttonLabels()).containsExactly("Accept", "Decline");
            assertThat(screen.bodyContains("Collect 3 ore")).isTrue();
        }

        @Test
        void acceptingRecordsTheQuestAndOpensProgress() {
            service.onGiverClicked(player.player(), "elder");
            screens.click("Accept");

            assertThat(player.lastActionBar()).isEqualTo("Quest accepted: Ore for the Forge");
            assertThat(screens.requireLast().buttonLabels()).containsExactly("Abandon", "Close");
            assertThat(service.conditionHolds(player.player(), "quest-active:gather-ore")).isTrue();
        }

        @Test
        void acceptingPublishesQuestAcceptedEvent() {
            service.onGiverClicked(player.player(), "elder");
            screens.click("Accept");

            List<QuestAcceptedEvent> fired = harness.events().ofType(QuestAcceptedEvent.class);
            assertThat(fired).hasSize(1);
            assertThat(fired.getFirst().player()).isEqualTo(player.player());
            assertThat(fired.getFirst().quest().id()).isEqualTo("gather-ore");
        }

        @Test
        void aDeclinedOfferPublishesNoEvent() {
            service.onGiverClicked(player.player(), "elder");
            screens.click("Decline");

            assertThat(harness.events().ofType(QuestAcceptedEvent.class)).isEmpty();
        }

        @Test
        void acceptedProgressSurvivesAReload() {
            acceptGatherOre();
            service.reportProgress(player.player(), "quota", "ore", 2);

            harness.quit(player);
            FakePlayer returning = harness.rejoin(player);

            service.onGiverClicked(returning.player(), "elder");
            assertThat(screens.requireLast().bodyContains("(2/3)")).isTrue();
        }

        @Test
        void decliningLeavesTheQuestUnaccepted() {
            service.onGiverClicked(player.player(), "elder");
            screens.click("Decline");

            assertThat(service.conditionHolds(player.player(), "quest-active:gather-ore")).isFalse();
            assertThat(player.dialogsClosed()).isEqualTo(1);
        }

        @Test
        void theOfferPreviewsRewardsAsAuthored() {
            service.onGiverClicked(player.player(), "quartermaster");

            RecordingScreens.Screen screen = screens.requireLast();
            assertThat(screen.bodyContains("+ 120 coins")).isTrue();
            assertThat(screen.bodyContains("+ 12.34 coins")).isTrue();
            assertThat(screen.bodyContains("+ 80 mining XP")).isTrue();
        }

        @Test
        void aGiverWithNothingToOfferIsNotHandled() {
            assertThat(service.onGiverClicked(player.player(), "nobody")).isFalse();
            assertThat(screens.count()).isZero();
        }

        @Test
        void startQuestAcceptsDirectlyAndRejectsAnUnavailableQuest() {
            assertThat(service.startQuest(player.player(), "gather-ore")).isTrue();
            assertThat(service.startQuest(player.player(), "gather-ore")).isFalse();
            assertThat(service.startQuest(player.player(), "two-step")).isFalse();
            assertThat(service.startQuest(player.player(), "no-such-quest")).isFalse();
        }
    }

    @Nested
    @DisplayName("progress reporting")
    class Progress {

        @Test
        void progressAccumulatesAndIsCappedAtTheRequiredCount() {
            acceptGatherOre();

            service.reportProgress(player.player(), "quota", "ore", 2);
            assertThat(player.lastActionBar()).contains("(2/3)");

            service.reportProgress(player.player(), "quota", "ore", 99);
            assertThat(player.lastActionBar()).contains("(3/3)");
        }

        @Test
        void reportingBeyondTheCapDoesNotWriteAgain() {
            acceptGatherOre();
            service.reportProgress(player.player(), "quota", "ore", 3);
            int writes = harness.repository().incrementCalls();

            service.reportProgress(player.player(), "quota", "ore", 5);

            assertThat(harness.repository().incrementCalls()).isEqualTo(writes);
        }

        @Test
        void aNonPositiveAmountIsIgnored() {
            acceptGatherOre();

            service.reportProgress(player.player(), "quota", "ore", 0);
            service.reportProgress(player.player(), "quota", "ore", -4);

            assertThat(harness.repository().incrementCalls()).isZero();
        }

        @Test
        void progressIsRoutedByTypeIdAndToken() {
            acceptGatherOre();

            service.reportProgress(player.player(), "quota", "timber", 3);
            service.reportProgress(player.player(), "other-type", "ore", 3);

            assertThat(harness.repository().incrementCalls()).isZero();
        }

        @Test
        void objectivesWithTheSameTokenAdvanceIndependentlyById() {
            service.startQuest(player.player(), "gather-ore");
            service.reportProgress(player.player(), "quota", "ore", 3);
            service.onGiverClicked(player.player(), "elder");
            screens.click("Complete");
            screens.clear();

            service.startQuest(player.player(), "two-step");
            service.reportProgress(player.player(), "quota", "ore", 2);

            service.onGiverClicked(player.player(), "elder");
            RecordingScreens.Screen screen = screens.requireLast();
            assertThat(screen.bodyContains("(2/2)")).isTrue();
            assertThat(screen.bodyContains("(2/4)")).isTrue();
        }

        @Test
        void progressForAPlayerWithNoCachedStateIsDropped() {
            FakePlayer stranger = harness.connectWithoutSeeding("Stranger");

            service.reportProgress(stranger.player(), "quota", "ore", 3);

            assertThat(harness.repository().incrementCalls()).isZero();
        }
    }

    @Nested
    @DisplayName("turn-in")
    class TurnIn {

        @Test
        void turningInCompletesTheQuestAndRunsEveryObjectiveHook() {
            acceptGatherOre();
            service.reportProgress(player.player(), "quota", "ore", 3);

            service.onGiverClicked(player.player(), "elder");
            assertThat(screens.requireLast().buttonLabels()).containsExactly("Complete", "Later");
            screens.click("Complete");

            assertThat(service.conditionHolds(player.player(), "quest-complete:gather-ore")).isTrue();
            assertThat(service.conditionHolds(player.player(), "quest-active:gather-ore")).isFalse();
            assertThat(TestObjectives.turnIns()).containsExactly("quota:ore");
            assertThat(screens.requireLast().bodyContains("Quest complete!")).isTrue();
        }

        @Test
        void turningInPublishesQuestCompletedEventWithTheCompletionCount() {
            acceptGatherOre();
            service.reportProgress(player.player(), "quota", "ore", 3);
            service.onGiverClicked(player.player(), "elder");

            screens.click("Complete");

            List<QuestCompletedEvent> fired = harness.events().ofType(QuestCompletedEvent.class);
            assertThat(fired).hasSize(1);
            assertThat(fired.getFirst().player()).isEqualTo(player.player());
            assertThat(fired.getFirst().quest().id()).isEqualTo("gather-ore");
            assertThat(fired.getFirst().timesCompleted()).isEqualTo(1);
        }

        @Test
        void aFailedCompletionWritePublishesNoEvent() {
            acceptGatherOre();
            service.reportProgress(player.player(), "quota", "ore", 3);
            harness.repository().failOn("complete");
            service.onGiverClicked(player.player(), "elder");

            screens.click("Complete");

            assertThat(harness.events().ofType(QuestCompletedEvent.class)).isEmpty();
        }

        @Test
        void anUnsatisfiedQuestCannotBeTurnedIn() {
            acceptGatherOre();
            service.reportProgress(player.player(), "quota", "ore", 1);

            service.onGiverClicked(player.player(), "elder");

            assertThat(screens.requireLast().buttonLabels()).containsExactly("Abandon", "Close");
            assertThat(harness.repository().completeCalls()).isZero();
        }

        @Test
        void aSecondCompleteClickIsRejectedByTheSingleShotGuard() {
            acceptGatherOre();
            service.reportProgress(player.player(), "quota", "ore", 3);
            service.onGiverClicked(player.player(), "elder");

            harness.mainThread().defer();
            screens.click("Complete");
            screens.click("Complete");
            harness.mainThread().drain();

            assertThat(harness.repository().completeCalls()).isEqualTo(1);
            assertThat(TestObjectives.turnIns()).containsExactly("quota:ore");
        }

        @Test
        void theGuardIsReleasedSoAFailedTurnInCanBeRetried() {
            acceptGatherOre();
            service.reportProgress(player.player(), "quota", "ore", 3);

            harness.repository().failOn("complete");
            service.onGiverClicked(player.player(), "elder");
            screens.click("Complete");

            assertThat(player.lastActionBar()).contains("Something went wrong");
            assertThat(service.conditionHolds(player.player(), "quest-complete:gather-ore")).isFalse();

            harness.repository().failOn(null);
            service.onGiverClicked(player.player(), "elder");
            screens.click("Complete");

            assertThat(service.conditionHolds(player.player(), "quest-complete:gather-ore")).isTrue();
        }

        @Test
        void aFailedTurnInGrantsNothingAndGivesBackWhatWasHandedIn() {
            acceptGatherOre();
            service.reportProgress(player.player(), "quota", "ore", 3);
            harness.repository().failOn("complete");

            service.onGiverClicked(player.player(), "elder");
            screens.click("Complete");

            assertThat(TestObjectives.rollbacks()).containsExactly("quota:ore");
            assertThat(screens.shown().stream().noneMatch(s -> s.bodyContains("Quest complete!"))).isTrue();
        }

        @Test
        void objectivesAreConsumedBeforeTheCompletionIsWritten() {
            acceptGatherOre();
            service.reportProgress(player.player(), "quota", "ore", 3);
            service.onGiverClicked(player.player(), "elder");

            // hold the post-write callback: what the objectives require is already gone by then,
            // so no second quest can be satisfied by it while the write is in flight
            harness.mainThread().defer();
            screens.click("Complete");

            assertThat(TestObjectives.turnIns()).containsExactly("quota:ore");
            assertThat(TestObjectives.rollbacks()).isEmpty();

            harness.mainThread().drain();
            assertThat(service.conditionHolds(player.player(), "quest-complete:gather-ore")).isTrue();
        }

        @Test
        void anObjectiveThatRefusesAbandonsTheTurnInAndUndoesTheEarlierOnes() {
            service.startQuest(player.player(), "double-hand-in");
            service.reportProgress(player.player(), "quota", "parcel", 1);
            service.reportProgress(player.player(), "quota", "seal", 1);
            service.onGiverClicked(player.player(), "broker");
            TestObjectives.refuse("seal");

            screens.click("Complete");

            assertThat(TestObjectives.turnIns()).containsExactly("first");
            assertThat(TestObjectives.rollbacks()).containsExactly("first");
            assertThat(harness.repository().completeCalls()).isZero();
            assertThat(service.conditionHolds(player.player(), "quest-active:double-hand-in")).isTrue();
            assertThat(player.lastActionBar()).contains("The seal is no longer yours");
        }

        @Test
        void aRepeatableQuestIsBlockedUntilItsCooldownElapses() {
            service.startQuest(player.player(), "repeatable-patrol");
            service.reportProgress(player.player(), "quota", "patrol", 1);
            service.onGiverClicked(player.player(), "captain");
            screens.click("Complete");
            screens.clear();

            assertThat(service.onGiverClicked(player.player(), "captain")).isFalse();
            assertThat(service.startQuest(player.player(), "repeatable-patrol")).isFalse();
        }

        @Test
        void completingUnlocksTheNextQuestInTheChain() {
            acceptGatherOre();
            service.reportProgress(player.player(), "quota", "ore", 3);
            service.onGiverClicked(player.player(), "elder");
            screens.click("Complete");
            screens.clear();

            service.onGiverClicked(player.player(), "elder");

            assertThat(screens.requireLast().title()).isEqualTo("Two Step");
        }
    }

    @Nested
    @DisplayName("reward delivery")
    class RewardDelivery {

        private static final String OWED = "132.34";

        private final RecordingEconomy economy = new RecordingEconomy();

        private QuestHarness paid;
        private FakePlayer earner;

        @BeforeEach
        void setUpRewards() {
            paid = new QuestHarness(QuestFixtures.parse(CONTENT),
                    new RewardService(quietLogger(), null, economy, null));
            earner = paid.join("Earner");
        }

        /** Accepts the paid errand, satisfies it, and opens its turn-in dialog. */
        private void readyPaidErrand() {
            paid.service().startQuest(earner.player(), "paid-errand");
            paid.service().reportProgress(earner.player(), "quota", "parcel", 1);
            paid.service().onGiverClicked(earner.player(), "quartermaster");
        }

        private BigDecimal earned() {
            return economy.balance(earner.uuid());
        }

        @Test
        void aSuccessfulTurnInPaysOutOnceAndLeavesNothingQueued() {
            readyPaidErrand();

            paid.screens().click("Complete");

            assertThat(earned()).isEqualByComparingTo(OWED);
            assertThat(paid.repository().pendingRewards(earner.uuid()).join()).isEmpty();
            assertThat(paid.screens().requireLast().bodyContains("+ 120 coins")).isTrue();
        }

        @Test
        void rewardsSurviveAShutdownBetweenTheCompletionAndTheGrant() {
            readyPaidErrand();

            paid.mainThread().defer();
            paid.screens().click("Complete");
            paid.mainThread().discard();

            assertThat(earned()).isEqualByComparingTo("0");
            assertThat(paid.repository().pendingRewards(earner.uuid()).join()).hasSize(1);

            paid.quit(earner);
            paid.rejoin(earner);

            assertThat(earned()).isEqualByComparingTo(OWED);
            assertThat(paid.repository().pendingRewards(earner.uuid()).join()).isEmpty();
            assertThat(earner.lastActionBar()).contains("Rewards you were owed");
        }

        @Test
        void aPlayerWhoLeavesBeforeTheGrantIsPaidOnTheirNextJoin() {
            readyPaidErrand();

            paid.mainThread().defer();
            paid.screens().click("Complete");
            paid.disconnect(earner);
            paid.mainThread().drain();

            assertThat(earned()).isEqualByComparingTo("0");

            paid.rejoin(earner);

            assertThat(earned()).isEqualByComparingTo(OWED);
        }

        @Test
        void aDeliveredQueueIsNotPaidASecondTimeOnTheNextJoin() {
            readyPaidErrand();
            paid.screens().click("Complete");

            paid.quit(earner);
            paid.rejoin(earner);

            assertThat(earned()).isEqualByComparingTo(OWED);
            assertThat(paid.repository().clearPendingCalls()).isEqualTo(1);
        }

        @Test
        void aJoinWithNothingQueuedClearsNothingAndSaysNothing() {
            paid.quit(earner);
            paid.rejoin(earner);

            assertThat(paid.repository().clearPendingCalls()).isZero();
            assertThat(earner.actionBars()).noneMatch(bar -> bar.contains("Rewards you were owed"));
        }

        @Test
        void currencyThatNeverLandsStaysQueuedAndIsRetriedOnTheNextJoin() {
            economy.fail();
            readyPaidErrand();

            paid.screens().click("Complete");

            assertThat(earned()).isEqualByComparingTo("0");
            assertThat(paid.repository().pendingRewards(earner.uuid()).join()).hasSize(1);

            economy.recover();
            paid.quit(earner);
            paid.rejoin(earner);

            assertThat(earned()).isEqualByComparingTo(OWED);
            assertThat(paid.repository().pendingRewards(earner.uuid()).join()).isEmpty();
        }

        @Test
        void rewardsQueuedForAQuestThatNoLongerExistsAreDroppedNotRetriedForever() {
            readyPaidErrand();
            paid.mainThread().defer();
            paid.screens().click("Complete");
            paid.mainThread().discard();

            paid.service().updateConfig(QuestFixtures.parse("""
                    quests:
                      unrelated:
                        giver-npc: elder
                        objectives:
                          - { type: quota, token: ore, amount: 1 }
                    """));
            paid.quit(earner);
            paid.rejoin(earner);

            assertThat(earned()).isEqualByComparingTo("0");
            assertThat(paid.repository().pendingRewards(earner.uuid()).join()).isEmpty();
        }
    }

    @Nested
    @DisplayName("giver priority")
    class GiverPriority {

        @Test
        void aReadyQuestOutranksAnActiveOneAndBothOutrankAnOffer() {
            service.startQuest(player.player(), "gather-ore");
            service.reportProgress(player.player(), "quota", "ore", 3);
            service.onGiverClicked(player.player(), "elder");
            screens.click("Complete");
            screens.clear();

            service.startQuest(player.player(), "two-step");
            service.onGiverClicked(player.player(), "elder");
            assertThat(screens.requireLast().buttonLabels()).containsExactly("Abandon", "Close");

            service.reportProgress(player.player(), "quota", "ore", 6);
            screens.clear();
            service.onGiverClicked(player.player(), "elder");
            assertThat(screens.requireLast().buttonLabels()).containsExactly("Complete", "Later");
        }

        @Test
        void anUnseededPlayerTriggersALoadAndDefersToTheNpcsOwnDialogue() {
            FakePlayer stranger = harness.connectWithoutSeeding("Stranger");

            assertThat(service.onGiverClicked(stranger.player(), "elder")).isFalse();
            assertThat(screens.count()).isZero();

            assertThat(service.onGiverClicked(stranger.player(), "elder")).isTrue();
        }
    }

    @Nested
    @DisplayName("snapshot objectives")
    class SnapshotObjectives {

        @Test
        void aSnapshotObjectiveIsReadLiveRatherThanPersisted() {
            service.startQuest(player.player(), "inspect");

            service.onGiverClicked(player.player(), "sage");
            assertThat(screens.requireLast().buttonLabels()).containsExactly("Abandon", "Close");
            assertThat(harness.repository().setProgressCalls()).isZero();

            TestObjectives.satisfy("inspected");
            screens.clear();

            service.onGiverClicked(player.player(), "sage");
            assertThat(screens.requireLast().buttonLabels()).containsExactly("Complete", "Later");
        }

        @Test
        void aSnapshotObjectiveThatLapsesBeforeTheClickIsRefused() {
            service.startQuest(player.player(), "inspect");
            TestObjectives.satisfy("inspected");
            service.onGiverClicked(player.player(), "sage");

            TestObjectives.unsatisfy("inspected");
            screens.click("Complete");

            assertThat(service.conditionHolds(player.player(), "quest-complete:inspect")).isFalse();
            assertThat(harness.repository().completeCalls()).isZero();
            assertThat(screens.requireLast().buttonLabels()).containsExactly("Abandon", "Close");
        }
    }

    @Nested
    @DisplayName("reach objectives")
    class Reach {

        private static final String REACH_CONTENT = """
                quests:
                  travel:
                    name: "Travel"
                    giver-npc: elder
                    objectives:
                      - { type: reach, dimension: rift1 }
                """;

        private QuestHarness reachHarness;

        @BeforeEach
        void setUpReach() {
            reachHarness = new QuestHarness(QuestFixtures.parse(REACH_CONTENT));
        }

        @Test
        void enteringTheTargetDimensionSatisfiesTheObjective() {
            FakePlayer traveller = reachHarness.join("Traveller");
            reachHarness.service().startQuest(traveller.player(), "travel");

            traveller.moveTo(FakePlayer.FakeWorld.of("sylphian", "rift1", "rift1"));
            reachHarness.service().onReach(traveller.player(), traveller.world());

            reachHarness.screens().clear();
            reachHarness.service().onGiverClicked(traveller.player(), "elder");
            assertThat(reachHarness.screens().requireLast().buttonLabels()).containsExactly("Complete", "Later");
        }

        @Test
        void aDifferentDimensionDoesNotSatisfyIt() {
            FakePlayer traveller = reachHarness.join("Traveller");
            reachHarness.service().startQuest(traveller.player(), "travel");

            traveller.moveTo(FakePlayer.FakeWorld.of("sylphian", "rift2", "rift2"));
            reachHarness.service().onReach(traveller.player(), traveller.world());

            reachHarness.screens().clear();
            reachHarness.service().onGiverClicked(traveller.player(), "elder");
            assertThat(reachHarness.screens().requireLast().buttonLabels()).containsExactly("Abandon", "Close");
        }

        @Test
        void aPlainWorldNameAlsoMatches() {
            FakePlayer traveller = reachHarness.join("Traveller");
            reachHarness.service().startQuest(traveller.player(), "travel");

            traveller.moveTo(FakePlayer.FakeWorld.of("rift1"));
            reachHarness.service().onReach(traveller.player(), traveller.world());

            reachHarness.screens().clear();
            reachHarness.service().onGiverClicked(traveller.player(), "elder");
            assertThat(reachHarness.screens().requireLast().buttonLabels()).containsExactly("Complete", "Later");
        }

        @Test
        void acceptingWhileAlreadyInTheDimensionSeedsItSatisfied() {
            FakePlayer traveller = reachHarness.join("Traveller");
            traveller.moveTo(FakePlayer.FakeWorld.of("sylphian", "rift1", "rift1"));

            reachHarness.service().startQuest(traveller.player(), "travel");

            assertThat(reachHarness.screens().requireLast().bodyContains("(1/1)")).isTrue();
        }

        @Test
        void reachIsNotAdvancedTwice() {
            FakePlayer traveller = reachHarness.join("Traveller");
            reachHarness.service().startQuest(traveller.player(), "travel");
            traveller.moveTo(FakePlayer.FakeWorld.of("sylphian", "rift1", "rift1"));

            reachHarness.service().onReach(traveller.player(), traveller.world());
            int writes = reachHarness.repository().setProgressCalls();
            reachHarness.service().onReach(traveller.player(), traveller.world());

            assertThat(reachHarness.repository().setProgressCalls()).isEqualTo(writes);
        }
    }

    @Nested
    @DisplayName("state loading")
    class StateLoading {

        @Test
        void seedingIsDeduplicatedWhileALoadIsInFlight() {
            FakePlayer stranger = harness.connectWithoutSeeding("Stranger");

            harness.mainThread().defer();
            service.seed(stranger.uuid());
            service.seed(stranger.uuid());
            assertThat(harness.mainThread().pending()).isEqualTo(1);
            harness.mainThread().drain();

            assertThat(service.conditionHolds(stranger.player(), "quest-active:anything")).isFalse();
            assertThat(service.startQuest(stranger.player(), "gather-ore")).isTrue();
        }

        @Test
        void aPlayerWhoLeavesBeforeTheLoadLandsIsNotCached() {
            FakePlayer stranger = harness.connectWithoutSeeding("Stranger");

            harness.mainThread().defer();
            service.seed(stranger.uuid());
            harness.disconnect(stranger);
            harness.mainThread().drain();

            assertThat(service.startQuest(stranger.player(), "gather-ore")).isFalse();
        }

        @Test
        void seedingIsRetryableAfterAFailedLoad() {
            FakePlayer stranger = harness.connectWithoutSeeding("Stranger");
            harness.repository().failOn("load");

            service.seed(stranger.uuid());
            assertThat(service.startQuest(stranger.player(), "gather-ore")).isFalse();

            harness.repository().failOn(null);
            service.seed(stranger.uuid());

            assertThat(service.startQuest(stranger.player(), "gather-ore")).isTrue();
        }

        @Test
        void forgettingDropsTheCachedState() {
            acceptGatherOre();
            service.forget(player.uuid());

            assertThat(service.conditionHolds(player.player(), "quest-active:gather-ore")).isFalse();
        }
    }

    /** A failed state write must pull the cache back to what the database actually holds. */
    @Nested
    @DisplayName("failed state writes")
    class FailedWrites {

        @Test
        void aFailedAcceptDoesNotLeaveAPhantomActiveQuest() {
            harness.repository().failOn("accept");

            service.startQuest(player.player(), "gather-ore");

            assertThat(player.actionBars()).anyMatch(bar -> bar.contains("could not be saved"));
            assertThat(service.conditionHolds(player.player(), "quest-active:gather-ore")).isFalse();

            harness.repository().failOn(null);
            screens.clear();
            service.onGiverClicked(player.player(), "elder");
            assertThat(screens.requireLast().buttonLabels()).contains("Accept");
        }

        @Test
        void aFailedProgressWriteRollsTheCacheBackToTheStoredValue() {
            acceptGatherOre();
            harness.repository().failOn("incrementProgress");

            service.reportProgress(player.player(), "quota", "ore", 2);

            assertThat(player.actionBars()).anyMatch(bar -> bar.contains("could not be saved"));

            harness.repository().failOn(null);
            service.onGiverClicked(player.player(), "elder");
            assertThat(screens.requireLast().bodyContains("(0/3)")).isTrue();
        }

        @Test
        void aFailedReachWriteRollsTheCacheBackToTheStoredValue() {
            QuestHarness reachHarness = new QuestHarness(QuestFixtures.parse("""
                    quests:
                      travel:
                        name: "Travel"
                        giver-npc: elder
                        objectives:
                          - { type: reach, dimension: rift1 }
                    """));
            FakePlayer traveller = reachHarness.join("Traveller");
            reachHarness.service().startQuest(traveller.player(), "travel");
            reachHarness.repository().failOn("setProgress");

            traveller.moveTo(FakePlayer.FakeWorld.of("sylphian", "rift1", "rift1"));
            reachHarness.service().onReach(traveller.player(), traveller.world());

            assertThat(traveller.actionBars()).anyMatch(bar -> bar.contains("could not be saved"));

            reachHarness.repository().failOn(null);
            reachHarness.screens().clear();
            reachHarness.service().onGiverClicked(traveller.player(), "elder");
            assertThat(reachHarness.screens().requireLast().bodyContains("(0/1)")).isTrue();
        }

        @Test
        void aFailedFlagWriteDoesNotLeaveTheFlagSet() {
            harness.repository().failOn("setFlag");

            service.setFlag(player.player(), "trial-path", "sword");

            assertThat(service.flag(player.player(), "trial-path")).isNull();
        }

        @Test
        void aSucceedingWriteResyncsNothing() {
            acceptGatherOre();

            service.reportProgress(player.player(), "quota", "ore", 2);

            assertThat(player.actionBars()).noneMatch(bar -> bar.contains("could not be saved"));
            assertThat(service.conditionHolds(player.player(), "quest-active:gather-ore")).isTrue();
        }
    }

    @Nested
    @DisplayName("flags")
    class Flags {

        @Test
        void aFlagIsCachedPersistedAndReadableAsACondition() {
            service.setFlag(player.player(), "trial-path", "sword");

            assertThat(service.flag(player.player(), "trial-path")).isEqualTo("sword");
            assertThat(service.conditionHolds(player.player(), "flag:trial-path=sword")).isTrue();
            assertThat(service.conditionHolds(player.player(), "flag:trial-path=bow")).isFalse();
            assertThat(service.conditionHolds(player.player(), "flag:trial-path")).isTrue();
        }

        @Test
        void aBareFlagArgumentDefaultsToTrue() {
            service.setFlagArg(player.player(), "met-elder");

            assertThat(service.flag(player.player(), "met-elder")).isEqualTo("true");
        }

        @Test
        void aKeyValueFlagArgumentIsSplitAndTrimmed() {
            service.setFlagArg(player.player(), " trial-path = bow ");

            assertThat(service.flag(player.player(), "trial-path")).isEqualTo("bow");
        }

        @Test
        void anEmptyKeyIsIgnored() {
            service.setFlagArg(player.player(), "=value");

            assertThat(service.flag(player.player(), "")).isNull();
        }

        @Test
        void flagsSurviveAReload() {
            service.setFlag(player.player(), "trial-path", "sword");
            harness.quit(player);

            FakePlayer returning = harness.rejoin(player);

            assertThat(service.flag(returning.player(), "trial-path")).isEqualTo("sword");
        }

        @Test
        void anUnknownConditionPrefixIsFalseAndABlankOneIsTrue() {
            assertThat(service.conditionHolds(player.player(), "nonsense:whatever")).isFalse();
            assertThat(service.conditionHolds(player.player(), "")).isTrue();
        }
    }

    @Nested
    @DisplayName("admin reset")
    class Reset {

        @Test
        void resetClearsActiveProgressAndCompletion() {
            acceptGatherOre();
            service.reportProgress(player.player(), "quota", "ore", 3);
            service.onGiverClicked(player.player(), "elder");
            screens.click("Complete");
            screens.clear();

            service.reset(player.uuid(), "gather-ore").join();

            assertThat(service.conditionHolds(player.player(), "quest-complete:gather-ore")).isFalse();
            assertThat(service.conditionHolds(player.player(), "quest-active:gather-ore")).isFalse();
            assertThat(service.startQuest(player.player(), "gather-ore")).isTrue();
        }

        @Test
        void theReturnedFutureCompletesOnlyAfterTheCacheHasBeenCleared() {
            acceptGatherOre();
            AtomicBoolean clearedOnCompletion = new AtomicBoolean();

            harness.mainThread().defer();
            var future = service.reset(player.uuid(), "gather-ore").thenRun(() ->
                    clearedOnCompletion.set(!service.conditionHolds(player.player(), "quest-active:gather-ore")));

            assertThat(future).isNotDone();
            assertThat(service.conditionHolds(player.player(), "quest-active:gather-ore")).isTrue();

            harness.mainThread().drain();

            assertThat(future).isDone();
            assertThat(service.conditionHolds(player.player(), "quest-active:gather-ore")).isFalse();
            assertThat(clearedOnCompletion).as("cache must already be clear when the future resolves").isTrue();
        }

        @Test
        void aFailedResetCompletesTheFutureExceptionally() {
            acceptGatherOre();
            harness.repository().failOn("reset");

            assertThat(service.reset(player.uuid(), "gather-ore")).isCompletedExceptionally();
            assertThat(service.conditionHolds(player.player(), "quest-active:gather-ore")).isTrue();
        }
    }

    @Nested
    @DisplayName("abandon")
    class Abandon {

        @Test
        void abandonAsksToConfirmBeforeDoingAnything() {
            acceptGatherOre();
            service.onGiverClicked(player.player(), "elder");

            screens.click("Abandon");

            assertThat(screens.requireLast().buttonLabels()).containsExactly("Abandon", "Back");
            assertThat(service.conditionHolds(player.player(), "quest-active:gather-ore")).isTrue();
        }

        @Test
        void backReturnsToProgressWithoutAbandoning() {
            acceptGatherOre();
            service.onGiverClicked(player.player(), "elder");
            screens.click("Abandon");

            screens.click("Back");

            assertThat(screens.requireLast().buttonLabels()).containsExactly("Abandon", "Close");
            assertThat(service.conditionHolds(player.player(), "quest-active:gather-ore")).isTrue();
        }

        @Test
        void confirmingClearsActiveStateAndProgressSoTheGiverOffersItAgain() {
            acceptGatherOre();
            service.reportProgress(player.player(), "quota", "ore", 2);
            service.onGiverClicked(player.player(), "elder");
            screens.click("Abandon");

            screens.click("Abandon");

            assertThat(player.lastActionBar()).isEqualTo("Abandoned: Ore for the Forge");
            assertThat(service.conditionHolds(player.player(), "quest-active:gather-ore")).isFalse();
            assertThat(service.startQuest(player.player(), "gather-ore")).isTrue();
        }

        @Test
        void abandoningOneQuestLeavesAnothersCompletionAlone() {
            acceptGatherOre();
            service.reportProgress(player.player(), "quota", "ore", 3);
            service.onGiverClicked(player.player(), "elder");
            screens.click("Complete");
            service.startQuest(player.player(), "two-step");
            screens.clear();

            service.onGiverClicked(player.player(), "elder");
            screens.click("Abandon");
            screens.click("Abandon");

            assertThat(service.conditionHolds(player.player(), "quest-complete:gather-ore")).isTrue();
        }

        @Test
        void abandoningAFreshRunLeavesAnEarlierCompletionOfTheSameQuestAlone() {
            PlayerQuestState state = new PlayerQuestState();
            state.startActive("repeatable-patrol");
            state.complete("repeatable-patrol", 1_000L);
            state.startActive("repeatable-patrol");

            state.abandon("repeatable-patrol");

            assertThat(state.isActive("repeatable-patrol")).isFalse();
            assertThat(state.isCompleted("repeatable-patrol")).isTrue();
            assertThat(state.timesCompleted("repeatable-patrol")).isEqualTo(1);
        }

        @Test
        void aFailedAbandonWriteResyncsRatherThanLeavingAPhantomDrop() {
            acceptGatherOre();
            harness.repository().failOn("abandon");
            service.onGiverClicked(player.player(), "elder");
            screens.click("Abandon");

            screens.click("Abandon");

            assertThat(player.actionBars()).anyMatch(bar -> bar.contains("could not be saved"));
            assertThat(service.conditionHolds(player.player(), "quest-active:gather-ore")).isTrue();
        }
    }

    @Nested
    @DisplayName("quest log")
    class QuestLog {

        @Test
        void theLogListsOnlyActiveQuestsAndLabelsReadiness() {
            acceptGatherOre();

            service.showLog(player.player());
            RecordingScreens.Screen screen = screens.requireLast();
            assertThat(screen.title()).isEqualTo("Quests");
            assertThat(screen.buttonLabels()).containsExactly("Ore for the Forge (active)", "Close");

            service.reportProgress(player.player(), "quota", "ore", 3);
            screens.clear();

            service.showLog(player.player());
            assertThat(screens.requireLast().buttonLabels()).containsExactly("Ore for the Forge (ready)", "Close");
        }

        @Test
        void anEmptyLogExplainsItself() {
            service.showLog(player.player());

            RecordingScreens.Screen screen = screens.requireLast();
            assertThat(screen.buttonLabels()).containsExactly("Close");
            assertThat(screen.bodyContains("no active quests")).isTrue();
        }

        @Test
        void aQuestThatBecomesReadyWhileTheLogIsOpenOpensTurnIn() {
            acceptGatherOre();
            service.showLog(player.player());

            service.reportProgress(player.player(), "quota", "ore", 3);
            screens.click("Ore for the Forge (active)");

            assertThat(screens.requireLast().buttonLabels()).containsExactly("Complete", "Later");
        }

        @Test
        void anUnseededPlayerIsToldToWait() {
            FakePlayer stranger = harness.connectWithoutSeeding("Stranger");

            service.showLog(stranger.player());

            assertThat(stranger.lastActionBar()).contains("Loading your quests");
            assertThat(screens.count()).isZero();
        }
    }

    @Nested
    @DisplayName("questline tree")
    class Tree {

        @Test
        void theConsoleTreeListsQuestlinesAndTheirSteps() {
            QuestConfig config = QuestFixtures.parse("""
                    questlines:
                      intro:
                        name: "Intro"
                        steps: [gather-ore, two-step]
                    quests:
                      gather-ore:
                        giver-npc: elder
                        objectives:
                          - { type: quota, token: ore, amount: 1 }
                      two-step:
                        giver-npc: elder
                        objectives:
                          - { type: quota, token: ore, amount: 1 }
                    """);
            QuestService treeService = new QuestHarness(config).service();

            assertThat(treeService.treeText(null))
                    .anySatisfy(line -> assertThat(line).contains("Questline: intro"))
                    .anySatisfy(line -> assertThat(line).contains("gather-ore -> two-step"))
                    .anySatisfy(line -> assertThat(line).contains("two-step (end)"));
        }

        @Test
        void anUnknownQuestlineSaysSo() {
            assertThat(service.treeText("nope")).containsExactly("No questline 'nope'.");
        }
    }

    private static Logger quietLogger() {
        Logger logger = Logger.getLogger("quest-service-test-" + UUID.randomUUID());
        logger.setUseParentHandlers(false);
        logger.setLevel(Level.OFF);
        return logger;
    }

    /** An economy that banks deposits in memory so a test can assert what was paid out. */
    private static final class RecordingEconomy implements EconomyAccess {

        private final Map<UUID, BigDecimal> balances = new ConcurrentHashMap<>();
        private boolean failing;

        BigDecimal balance(UUID uuid) {
            return balances.getOrDefault(uuid, BigDecimal.ZERO);
        }

        /** Makes every later deposit fail, as an economy database outage would. */
        void fail() {
            failing = true;
        }

        /** Lets deposits land again. */
        void recover() {
            failing = false;
        }

        @Override
        public CompletableFuture<Void> deposit(UUID uuid, BigDecimal amount) {
            if (failing) return CompletableFuture.failedFuture(new IllegalStateException("economy unavailable"));
            balances.merge(uuid, amount, BigDecimal::add);
            return CompletableFuture.completedFuture(null);
        }
    }
}
