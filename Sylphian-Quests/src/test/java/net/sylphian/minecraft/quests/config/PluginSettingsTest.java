package net.sylphian.minecraft.quests.config;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** {@code strict-validation} defaults to false and reads the same way on every build path. */
class PluginSettingsTest {

    @Test
    void defaultsToNonStrict() {
        assertThat(PluginSettings.from(new YamlConfiguration()).strictValidation()).isFalse();
        assertThat(PluginSettings.DEFAULT.strictValidation()).isFalse();
    }

    @Test
    void readsAnExplicitTrue() {
        YamlConfiguration cfg = new YamlConfiguration();
        cfg.set("strict-validation", true);

        assertThat(PluginSettings.from(cfg).strictValidation()).isTrue();
    }
}
