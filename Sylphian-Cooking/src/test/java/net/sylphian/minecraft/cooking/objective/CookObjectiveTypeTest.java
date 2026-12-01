package net.sylphian.minecraft.cooking.objective;

import net.sylphian.minecraft.quests.api.ObjectiveContext;
import net.sylphian.minecraft.quests.api.QuestObjective;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.logging.Logger;

import static org.assertj.core.api.Assertions.assertThat;

/** Verifies the contributed {@code cook} objective parse and matching, including the wildcard. */
class CookObjectiveTypeTest {

    private static final Logger LOG = Logger.getLogger("CookObjectiveTypeTest");
    private final CookObjectiveType type = new CookObjectiveType();

    private QuestObjective parse(Map<?, ?> raw) {
        return type.parse(new ObjectiveContext(raw, "test", null, LOG));
    }

    @Test
    void parsesSpecificRecipeAndMatchesItsId() {
        QuestObjective objective = parse(Map.of("recipe", "hearty_stew", "amount", 2));
        assertThat(objective).isInstanceOf(CookObjective.class);
        assertThat(objective.typeId()).isEqualTo("cook");
        assertThat(objective.eventTracked()).isTrue();
        assertThat(objective.requiredCount()).isEqualTo(2);
        assertThat(objective.matches("hearty_stew")).isTrue();
        assertThat(objective.matches("bread")).isFalse();
    }

    @Test
    void wildcardMatchesAnyCook() {
        QuestObjective objective = parse(Map.of("recipe", "any"));
        assertThat(objective.matches("hearty_stew")).isTrue();
        assertThat(objective.matches("bread")).isTrue();
        assertThat(objective.requiredCount()).isEqualTo(1);
    }

    @Test
    void blankRecipeIsSkipped() {
        assertThat(parse(Map.of("amount", 2))).isNull();
    }
}
