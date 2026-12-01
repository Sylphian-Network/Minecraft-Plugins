package net.sylphian.minecraft.quests.command;

import dev.jorel.commandapi.CommandAPICommand;
import net.sylphian.minecraft.quests.service.QuestService;

/** {@code /quests}: opens the player's quest log dialog. Requires {@code sylphian.quests.use}. */
public final class QuestsCommand {

    private final QuestService service;

    public QuestsCommand(QuestService service) {
        this.service = service;
    }

    /** Registers {@code /quests}. */
    public void register() {
        new CommandAPICommand("quests")
                .withPermission("sylphian.quests.use")
                .withShortDescription("View your active and available quests.")
                .executesPlayer((player, args) -> {
                    service.showLog(player);
                })
                .register();
    }
}
