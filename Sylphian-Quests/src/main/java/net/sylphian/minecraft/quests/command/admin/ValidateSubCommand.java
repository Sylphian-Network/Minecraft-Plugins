package net.sylphian.minecraft.quests.command.admin;

import dev.jorel.commandapi.arguments.Argument;
import dev.jorel.commandapi.arguments.LiteralArgument;
import dev.jorel.commandapi.executors.CommandArguments;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.sylphian.minecraft.quests.SylphianQuests;
import net.sylphian.minecraft.quests.command.SubCommand;
import net.sylphian.minecraft.quests.config.Issue;
import net.sylphian.minecraft.quests.config.Validation;
import net.sylphian.minecraft.quests.service.QuestService;
import org.bukkit.command.CommandSender;

import java.io.File;
import java.util.List;

/**
 * {@code /sylphian-quests validate [export]}: reports content problems. {@code export} writes a
 * full {@code validation-report.json} (status, summary, and the issues array), useful even when
 * the content is clean. For the questline graph, use {@code /sylphian-quests tree export}.
 */
public final class ValidateSubCommand implements SubCommand {

    private static final MiniMessage MINI = MiniMessage.miniMessage();

    private final SylphianQuests plugin;
    private final QuestService service;

    public ValidateSubCommand(SylphianQuests plugin, QuestService service) {
        this.plugin = plugin;
        this.service = service;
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
            sender.sendMessage(MINI.deserialize("<green>Sylphian-Quests content is valid: no problems found."));
            sender.sendMessage(MINI.deserialize(
                    "<gray>Use <white>/sylphian-quests tree export<gray> for a Graphviz DOT graph."));
        } else {
            sender.sendMessage(MINI.deserialize("<yellow>Sylphian-Quests content: <red>" + errors
                    + " error(s)<yellow>, " + warns + " warning(s)."));
            for (Issue issue : issues) {
                String colour = issue.severity() == Issue.Severity.ERROR ? "<red>" : "<gold>";
                sender.sendMessage(MINI.deserialize(colour + "- " + MINI.escapeTags(issue.where())
                        + ": <gray>" + MINI.escapeTags(issue.message())));
            }
        }

        if (export) {
            File file = Validation.writeReport(
                    plugin.getDataFolder(), service.config(), issues, plugin.getLogger());
            if (file != null) {
                sender.sendMessage(MINI.deserialize("<gray>Wrote report to <white>" + file.getName()));
            }
        }
    }
}
