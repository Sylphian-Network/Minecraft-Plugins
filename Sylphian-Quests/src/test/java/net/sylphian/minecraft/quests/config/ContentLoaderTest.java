package net.sylphian.minecraft.quests.config;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.Logger;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Merge-time id hygiene. An id that a {@code ConfigurationSection} would split apart, or that
 * the database could not store, has to be rejected loudly rather than silently disappearing.
 */
class ContentLoaderTest {

    @TempDir
    Path dataFolder;

    private ContentLoader.LoadResult merge() {
        return ContentLoader.merge(new YamlConfiguration(), dataFolder.toFile(), quietLogger());
    }

    private void chain(String fileName, String yaml) throws IOException {
        Path chains = dataFolder.resolve("chains");
        Files.createDirectories(chains);
        Files.writeString(chains.resolve(fileName), yaml, StandardCharsets.UTF_8);
    }

    private static Logger quietLogger() {
        Logger logger = Logger.getLogger("content-loader-test-" + UUID.randomUUID());
        logger.setUseParentHandlers(false);
        logger.setLevel(Level.OFF);
        return logger;
    }

    private static String quest(String id) {
        return """
                quests:
                  %s:
                    name: "Intro"
                    giver-npc: elder
                    objectives:
                      - { type: reach, dimension: rift1 }
                """.formatted(id);
    }

    @Test
    void wellFormedIdsLoadUnchanged() throws IOException {
        chain("line.yml", """
                name: "Line"
                steps: [ intro ]
                """ + quest("intro"));

        ContentLoader.LoadResult result = merge();

        assertThat(result.rejections()).isEmpty();
        assertThat(result.merged().getConfigurationSection("quests").getKeys(false)).containsExactly("intro");
        assertThat(result.merged().getConfigurationSection("questlines").getKeys(false)).containsExactly("line");
    }

    @Test
    void aQuestIdContainingADotIsRejectedRatherThanSplitIntoNestedSections() throws IOException {
        chain("line.yml", quest("chapter1.intro"));

        ContentLoader.LoadResult result = merge();

        // the whole point: no half-parsed 'chapter1' section is left behind
        assertThat(result.merged().getConfigurationSection("quests").getKeys(true)).isEmpty();
        assertThat(result.rejections()).singleElement().satisfies(rejection -> {
            assertThat(rejection.kind()).isEqualTo("quest");
            assertThat(rejection.id()).isEqualTo("chapter1.intro");
            assertThat(rejection.reason()).contains("'.'");
        });
    }

    @Test
    void aQuestIdTooLongForItsColumnIsRejected() throws IOException {
        String id = "q".repeat(65);
        chain("line.yml", quest(id));

        ContentLoader.LoadResult result = merge();

        assertThat(result.merged().getConfigurationSection("quests").getKeys(false)).isEmpty();
        assertThat(result.rejections()).singleElement()
                .satisfies(rejection -> assertThat(rejection.reason()).contains("65 characters"));
    }

    @Test
    void aQuestIdExactlyTheColumnWidthIsKept() throws IOException {
        String id = "q".repeat(64);
        chain("line.yml", quest(id));

        ContentLoader.LoadResult result = merge();

        assertThat(result.rejections()).isEmpty();
        assertThat(result.merged().getConfigurationSection("quests").getKeys(false)).containsExactly(id);
    }

    @Test
    void aFlagKeyContainingADotIsRejected() throws IOException {
        chain("line.yml", """
                flags:
                  story.path: { type: boolean }
                """ + quest("intro"));

        ContentLoader.LoadResult result = merge();

        assertThat(result.merged().getConfigurationSection("flags").getKeys(true)).isEmpty();
        assertThat(result.rejections()).singleElement()
                .satisfies(rejection -> assertThat(rejection.kind()).isEqualTo("flag"));
    }

    @Test
    void aDuplicateIdIsStillKeptFirstAndReported() throws IOException {
        chain("a.yml", quest("intro"));
        chain("b.yml", quest("intro"));

        ContentLoader.LoadResult result = merge();

        assertThat(result.rejections()).isEmpty();
        assertThat(result.duplicates()).singleElement()
                .satisfies(duplicate -> assertThat(duplicate.id()).isEqualTo("intro"));
    }
}
