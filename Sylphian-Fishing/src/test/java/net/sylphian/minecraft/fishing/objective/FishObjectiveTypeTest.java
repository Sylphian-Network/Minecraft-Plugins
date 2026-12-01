package net.sylphian.minecraft.fishing.objective;

import net.sylphian.minecraft.quests.api.ObjectiveContext;
import net.sylphian.minecraft.quests.api.QuestObjective;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.logging.Logger;

import static org.assertj.core.api.Assertions.assertThat;

/** Verifies the contributed {@code fish} objective parse and matching, including the wildcard. */
class FishObjectiveTypeTest {

    private static final Logger LOG = Logger.getLogger("FishObjectiveTypeTest");
    private final FishObjectiveType type = new FishObjectiveType();

    private QuestObjective parse(Map<?, ?> raw) {
        return type.parse(new ObjectiveContext(raw, "test", null, LOG));
    }

    @Test
    void parsesSpecificFishAndMatchesItsId() {
        QuestObjective objective = parse(Map.of("fish", "cod", "amount", 3));
        assertThat(objective).isInstanceOf(FishObjective.class);
        assertThat(objective.typeId()).isEqualTo("fish");
        assertThat(objective.eventTracked()).isTrue();
        assertThat(objective.requiredCount()).isEqualTo(3);
        assertThat(objective.matches("cod")).isTrue();
        assertThat(objective.matches("salmon")).isFalse();
    }

    @Test
    void wildcardMatchesAnyCatch() {
        QuestObjective objective = parse(Map.of("fish", "any"));
        assertThat(objective.matches("cod")).isTrue();
        assertThat(objective.matches("legendary")).isTrue();
        assertThat(objective.requiredCount()).isEqualTo(1);
    }

    @Test
    void starNormalizesToWildcard() {
        QuestObjective objective = parse(Map.of("fish", "*"));
        assertThat(objective.matches("anything")).isTrue();
    }

    @Test
    void blankFishIsSkipped() {
        assertThat(parse(Map.of("amount", 2))).isNull();
    }
}
