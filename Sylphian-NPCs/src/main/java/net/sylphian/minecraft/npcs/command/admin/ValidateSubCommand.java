package net.sylphian.minecraft.npcs.command.admin;

import dev.jorel.commandapi.arguments.Argument;
import dev.jorel.commandapi.arguments.LiteralArgument;
import dev.jorel.commandapi.executors.CommandArguments;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.sylphian.minecraft.npcs.SylphianNPCs;
import net.sylphian.minecraft.npcs.command.SubCommand;
import net.sylphian.minecraft.npcs.config.Issue;
import net.sylphian.minecraft.npcs.config.Validation;
import org.bukkit.command.CommandSender;

import java.io.File;
import java.util.List;

/** {@code /sylphian-npcs validate [export]}: reports content problems, optionally to a JSON file. */
public final class ValidateSubCommand implements SubCommand {

    private static final MiniMessage MINI = MiniMessage.miniMessage();

    private final SylphianNPCs plugin;

    public ValidateSubCommand(SylphianNPCs plugin) {
        this.plugin = plugin;
    }

    @Override
    public Argument<?> branch() {
        return new LiteralArgument("validate")
                .executes((CommandSender sender, CommandArguments ignored) -> report(sender, false))
                .then(new LiteralArgument("export")
                        .executes((CommandSender sender, CommandArguments ignored) -> report(sender, true)));
    }

    private void report(CommandSender sender, boolean export) {
        List<Issue> issues = plugin.validateContent();
        long errors = Validation.errorCount(issues);
        long warns = issues.size() - errors;

        if (issues.isEmpty()) {
            sender.sendMessage(MINI.deserialize("<green>Sylphian-NPCs content is valid: no problems found."));
        } else {
            sender.sendMessage(MINI.deserialize("<yellow>Sylphian-NPCs content: <red>" + errors
                    + " error(s)<yellow>, " + warns + " warning(s)."));
            for (Issue issue : issues) {
                String colour = issue.severity() == Issue.Severity.ERROR ? "<red>" : "<gold>";
                sender.sendMessage(MINI.deserialize(colour + "- " + issue.where() + ": <gray>" + issue.message()));
            }
        }

        if (export) {
            File file = Validation.writeReport(plugin.getDataFolder(), issues, plugin.getLogger());
            if (file != null) {
                sender.sendMessage(MINI.deserialize("<gray>Wrote report to <white>" + file.getName()));
            }
        }
    }
}
