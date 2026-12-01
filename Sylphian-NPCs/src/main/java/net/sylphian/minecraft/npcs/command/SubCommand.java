package net.sylphian.minecraft.npcs.command;

import dev.jorel.commandapi.arguments.Argument;

/**
 * A single subcommand contributing one literal branch to a command tree.
 */
public interface SubCommand {

    /**
     * @return the built literal argument branch, ready to attach under {@code /sylphian-npcs}
     */
    Argument<?> branch();
}
