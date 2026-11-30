package net.sylphian.minecraft.quests.command.admin;

import dev.jorel.commandapi.arguments.Argument;
import dev.jorel.commandapi.arguments.ArgumentSuggestions;
import dev.jorel.commandapi.arguments.LiteralArgument;
import dev.jorel.commandapi.arguments.StringArgument;
import dev.jorel.commandapi.executors.CommandArguments;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.sylphian.minecraft.quests.command.SubCommand;
import net.sylphian.minecraft.quests.service.QuestService;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.CommandSender;
import org.jspecify.annotations.Nullable;

import java.util.Arrays;
import java.util.Objects;
import java.util.UUID;

/**
 * {@code /sylphian-quests reset <player> <quest>}: clears a player's state for one quest.
 *
 * <p>Takes a plain name rather than an online-only entity selector, since CommandAPI 11 has no
 * offline-player argument type: the repository is keyed on UUID and the common case, a player
 * stuck on a quest, asks for help after already logging off. The name is resolved against
 * {@link Bukkit#getOfflinePlayers()}, the server's local record of everyone who has ever
 * joined, which is a cached read rather than a blocking Mojang lookup.</p>
 */
public final class ResetSubCommand implements SubCommand {

    private static final MiniMessage MINI = MiniMessage.miniMessage();

    private final QuestService service;

    public ResetSubCommand(QuestService service) {
        this.service = service;
    }

    @Override
    public Argument<?> branch() {
        return new LiteralArgument("reset")
                .then(new StringArgument("player")
                        .replaceSuggestions(ArgumentSuggestions.strings(info ->
                                Arrays.stream(Bukkit.getOfflinePlayers())
                                        .map(OfflinePlayer::getName)
                                        .filter(Objects::nonNull)
                                        .toArray(String[]::new)))
                        .then(new StringArgument("quest")
                                .replaceSuggestions(ArgumentSuggestions.strings(info ->
                                        service.config().quests().keySet().toArray(new String[0])))
                                .executes((CommandSender sender, CommandArguments args) -> {
                                    String name = (String) args.get("player");
                                    String questId = (String) args.get("quest");
                                    UUID uuid = resolve(name);
                                    if (uuid == null) {
                                        sender.sendMessage(MINI.deserialize("<red>No player named '" + name
                                                + "' has joined this server before."));
                                        return;
                                    }
                                    // whenComplete, not thenRun: a dropped failure would look
                                    // exactly like a successful reset to the operator
                                    service.reset(uuid, questId)
                                            .whenComplete((ignored, error) -> sender.sendMessage(error == null
                                                    ? MINI.deserialize("<green>Reset quest '" + questId + "' for "
                                                            + name + ".")
                                                    : MINI.deserialize("<red>Failed to reset quest '" + questId
                                                            + "' for " + name + "; see the console.")));
                                })));
    }

    /** Resolves a name against every offline player the server has ever seen, case-insensitively. */
    private static @Nullable UUID resolve(String name) {
        for (OfflinePlayer candidate : Bukkit.getOfflinePlayers()) {
            if (name.equalsIgnoreCase(candidate.getName())) {
                return candidate.getUniqueId();
            }
        }
        return null;
    }
}
