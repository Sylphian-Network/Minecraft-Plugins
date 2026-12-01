package net.sylphian.minecraft.auction.command;

import dev.jorel.commandapi.arguments.Argument;

/** A single subcommand contributing one literal branch to the {@code /ah} command tree. */
public interface SubCommand {

    /** @return the built literal argument branch, ready to attach under {@code /ah} (or {@code /ah admin}). */
    Argument<?> branch();
}
