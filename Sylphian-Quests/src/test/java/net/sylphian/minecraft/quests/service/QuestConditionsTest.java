package net.sylphian.minecraft.quests.service;

import net.sylphian.minecraft.quests.db.models.PlayerQuestSnapshot;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Covers the {@code flag} / {@code quest-complete} / {@code quest-active} condition grammar. */
class QuestConditionsTest {

    private PlayerQuestState state;

    @BeforeEach
    void setUp() {
        state = PlayerQuestState.from(new PlayerQuestSnapshot(
                Map.of("running", 100L),
                Map.of("running", Map.of("step", 1)),
                Map.of("finished", 200L),
                Map.of("finished", 1),
                Map.of("trial-path", "sword", "disabled", "false", "bandits-slain", "7")));
    }

    /**
     * An unset flag satisfies no operator, so a player who has not made a choice falls
     * into no branch.
     */
    @Nested
    @DisplayName("an unset flag")
    class UnsetFlag {

        @Test
        void satisfiesNoEqualityComparison() {
            assertThat(QuestConditions.test(null, state, "flag:never-set=anything")).isFalse();
            assertThat(QuestConditions.test(null, state, "flag:never-set!=anything")).isFalse();
        }

        @Test
        void satisfiesNoNumericComparison() {
            assertThat(QuestConditions.test(null, state, "flag:never-set>0")).isFalse();
            assertThat(QuestConditions.test(null, state, "flag:never-set>=0")).isFalse();
            assertThat(QuestConditions.test(null, state, "flag:never-set<99")).isFalse();
            assertThat(QuestConditions.test(null, state, "flag:never-set<=99")).isFalse();
        }

        @Test
        void isTheOnlyThingNotMatches() {
            assertThat(QuestConditions.test(null, state, "not(flag:never-set)")).isTrue();
            assertThat(QuestConditions.test(null, state, "not(flag:trial-path)")).isFalse();
        }
    }

    @Nested
    @DisplayName("inequality")
    class Inequality {

        @Test
        void matchesOnlyWhenTheFlagIsSetAndDifferent() {
            assertThat(QuestConditions.test(null, state, "flag:trial-path!=bow")).isTrue();
            assertThat(QuestConditions.test(null, state, "flag:trial-path!=sword")).isFalse();
        }
    }

    @Nested
    @DisplayName("numeric comparison")
    class Numeric {

        @Test
        void comparesTheStoredNumber() {
            assertThat(QuestConditions.test(null, state, "flag:bandits-slain>5")).isTrue();
            assertThat(QuestConditions.test(null, state, "flag:bandits-slain>7")).isFalse();
            // '>=7' must not parse as '>' with a value of '=7'
            assertThat(QuestConditions.test(null, state, "flag:bandits-slain>=7")).isTrue();
            assertThat(QuestConditions.test(null, state, "flag:bandits-slain<10")).isTrue();
            assertThat(QuestConditions.test(null, state, "flag:bandits-slain<=7")).isTrue();
        }

        @Test
        void aNonNumericStoredValueNeverCompares() {
            assertThat(QuestConditions.test(null, state, "flag:trial-path>1")).isFalse();
            assertThat(QuestConditions.test(null, state, "flag:trial-path<1")).isFalse();
        }
    }

    @Nested
    @DisplayName("combinators")
    class Combinators {

        @Test
        void andRequiresEveryBranch() {
            assertThat(QuestConditions.test(null, state,
                    "and(quest-complete:finished, flag:trial-path=sword)")).isTrue();
            assertThat(QuestConditions.test(null, state,
                    "and(quest-complete:finished, flag:trial-path=bow)")).isFalse();
        }

        @Test
        void orRequiresOneBranch() {
            assertThat(QuestConditions.test(null, state,
                    "or(flag:trial-path=bow, flag:trial-path=sword)")).isTrue();
            assertThat(QuestConditions.test(null, state,
                    "or(flag:trial-path=bow, flag:trial-path=axe)")).isFalse();
        }

        @Test
        void notInverts() {
            assertThat(QuestConditions.test(null, state, "not(quest-complete:finished)")).isFalse();
            assertThat(QuestConditions.test(null, state, "not(quest-complete:never)")).isTrue();
        }

        @Test
        void nestingSplitsOnTopLevelCommasOnly() {
            assertThat(QuestConditions.test(null, state,
                    "and(quest-complete:finished, or(flag:trial-path=bow, flag:trial-path=sword))")).isTrue();
            assertThat(QuestConditions.test(null, state,
                    "or(and(quest-active:running, flag:trial-path=bow), flag:bandits-slain>=7)")).isTrue();
        }

        @Test
        void aMalformedExpressionIsFalseRatherThanThrowing() {
            assertThat(QuestConditions.test(null, state, "and(flag:trial-path=sword")).isFalse();
            assertThat(QuestConditions.test(null, state, "not(a, b)")).isFalse();
            assertThat(QuestConditions.test(null, state, "and()")).isFalse();
        }
    }

    @Nested
    @DisplayName("syntax checking")
    class Syntax {

        @Test
        void wellFormedExpressionsReportNoError() {
            assertThat(QuestConditions.syntaxError("flag:trial-path=sword")).isNull();
            assertThat(QuestConditions.syntaxError("and(flag:a=1, or(flag:b=2, not(flag:c)))")).isNull();
            assertThat(QuestConditions.syntaxError(null)).isNull();
        }

        @Test
        void anUnknownPrefixIsReported() {
            assertThat(QuestConditions.syntaxError("flags:typo=1")).contains("unknown condition prefix");
        }

        @Test
        void unbalancedParenthesesAreReported() {
            assertThat(QuestConditions.syntaxError("and(flag:a=1")).contains("unbalanced '('");
            assertThat(QuestConditions.syntaxError("or(flag:a=1, flag:b=2))")).contains("unbalanced");
        }

        @Test
        void aNonNumericValueOnAnOrderingOperatorIsReported() {
            assertThat(QuestConditions.syntaxError("flag:count>lots")).contains("is not a number");
        }

        @Test
        void aMissingArgumentIsReported() {
            assertThat(QuestConditions.syntaxError("quest-complete:")).contains("needs an argument");
            assertThat(QuestConditions.syntaxError("flag:key=")).contains("needs a value");
        }
    }

    @Nested
    @DisplayName("analysis helpers")
    class Analysis {

        @Test
        void completionDependenciesFindQuestsAndIgnoreFlags() {
            assertThat(QuestConditions.completionDependencies(
                    "and(quest-complete:one, or(flag:x=1, quest-complete:two))"))
                    .containsExactly("one", "two");
            assertThat(QuestConditions.completionDependencies("flag:x=1")).isEmpty();
        }

        @Test
        void flagReadsReportKeyOperatorAndValue() {
            assertThat(QuestConditions.flagReads("or(flag:a=1, flag:b>2, flag:c)"))
                    .extracting(QuestConditions.FlagRead::key)
                    .containsExactly("a", "b", "c");
            assertThat(QuestConditions.flagReads("flag:b>2").getFirst().numeric()).isTrue();
            assertThat(QuestConditions.flagReads("flag:c").getFirst().isPresenceTest()).isTrue();
        }

        @Test
        void inequalityIsDetectedForTheAuthoringWarning() {
            assertThat(QuestConditions.usesInequality("flag:a!=b")).isTrue();
            assertThat(QuestConditions.usesInequality("flag:a=b")).isFalse();
        }
    }

    @Test
    void nullAndBlankConditionsAlwaysHold() {
        assertThat(QuestConditions.test(null, state, null)).isTrue();
        assertThat(QuestConditions.test(null, state, "")).isTrue();
        assertThat(QuestConditions.test(null, state, "   ")).isTrue();
    }

    @Test
    void questCompleteMatchesOnlyCompletedQuests() {
        assertThat(QuestConditions.test(null, state, "quest-complete:finished")).isTrue();
        assertThat(QuestConditions.test(null, state, "quest-complete:running")).isFalse();
        assertThat(QuestConditions.test(null, state, "quest-complete:unknown")).isFalse();
    }

    @Test
    void questActiveMatchesOnlyActiveQuests() {
        assertThat(QuestConditions.test(null, state, "quest-active:running")).isTrue();
        assertThat(QuestConditions.test(null, state, "quest-active:finished")).isFalse();
        assertThat(QuestConditions.test(null, state, "quest-active:unknown")).isFalse();
    }

    @Test
    void aBareFlagChecksPresenceRatherThanValue() {
        assertThat(QuestConditions.test(null, state, "flag:trial-path")).isTrue();
        assertThat(QuestConditions.test(null, state, "flag:missing")).isFalse();
    }

    @Test
    void aFlagSetToFalseDoesNotCountAsPresent() {
        assertThat(QuestConditions.test(null, state, "flag:disabled")).isFalse();
    }

    @Test
    void aFlagComparisonMatchesTheExactValue() {
        assertThat(QuestConditions.test(null, state, "flag:trial-path=sword")).isTrue();
        assertThat(QuestConditions.test(null, state, "flag:trial-path=bow")).isFalse();
        assertThat(QuestConditions.test(null, state, "flag:missing=sword")).isFalse();
    }

    @Test
    void anExplicitFalseComparisonStillMatches() {
        assertThat(QuestConditions.test(null, state, "flag:disabled=false")).isTrue();
    }

    @Test
    void anUnknownPrefixIsFalseRatherThanThrowing() {
        assertThat(QuestConditions.test(null, state, "reputation:elders")).isFalse();
        assertThat(QuestConditions.test(null, state, "noseparator")).isFalse();
    }
}
