package net.sylphian.minecraft.quests.config;

import org.bukkit.configuration.file.FileConfiguration;

/**
 * Immutable snapshot of Sylphian-Quests' own {@code config.yml} settings, as opposed to
 * {@link QuestConfig}, which holds the quest content parsed from {@code chains/} and
 * {@code templates/}.
 *
 * @param strictValidation reject a content build with errors, keeping the previous configuration,
 *                         on both {@code /sylphian-quests reload} and the startup build
 */
public record PluginSettings(boolean strictValidation) {

    public static final PluginSettings DEFAULT = new PluginSettings(false);

    /** Builds a settings snapshot from disk. */
    public static PluginSettings from(FileConfiguration cfg) {
        return new PluginSettings(cfg.getBoolean("strict-validation", false));
    }
}
