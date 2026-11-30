package net.sylphian.minecraft.quests;

import net.sylphian.minecraft.quests.config.QuestConfig;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

import java.util.logging.Logger;

/**
 * Shared helpers for headless content tests.
 *
 * <p>Use {@code reach} and {@code collect} objectives here; {@code kill} resolves an
 * {@code EntityType} through Bukkit's {@code Registry}, which needs a live server.</p>
 */
public final class QuestFixtures {

    private static final Logger LOGGER = Logger.getLogger("QuestFixtures");

    private QuestFixtures() {
    }

    /**
     * Parses inline YAML into a quest config.
     *
     * @param yaml the content, in the same shape {@code ContentLoader} produces
     * @return the parsed config
     * @throws RuntimeException if the YAML itself is malformed
     */
    public static QuestConfig parse(String yaml) {
        return parse(yaml, LOGGER);
    }

    /**
     * Parses inline YAML into a quest config, reporting through a caller-supplied logger.
     *
     * @param yaml   the content, in the same shape {@code ContentLoader} produces
     * @param logger the logger parse warnings are written to
     * @return the parsed config
     * @throws RuntimeException if the YAML itself is malformed
     */
    public static QuestConfig parse(String yaml, Logger logger) {
        YamlConfiguration config = new YamlConfiguration();
        try {
            config.loadFromString(yaml);
        } catch (InvalidConfigurationException e) {
            throw new RuntimeException(e);
        }
        return QuestConfig.from(config, logger);
    }
}
