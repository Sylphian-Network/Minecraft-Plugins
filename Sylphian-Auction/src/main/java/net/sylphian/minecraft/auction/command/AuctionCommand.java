package net.sylphian.minecraft.auction.command;

import dev.jorel.commandapi.CommandTree;
import dev.jorel.commandapi.arguments.LiteralArgument;
import dev.jorel.commandapi.executors.CommandArguments;
import net.sylphian.minecraft.auction.command.admin.PlayerListingsSubCommand;
import net.sylphian.minecraft.auction.command.admin.RemoveSubCommand;
import net.sylphian.minecraft.auction.command.admin.ReloadSubCommand;
import net.sylphian.minecraft.auction.command.player.BrowseSubCommand;
import net.sylphian.minecraft.auction.command.player.CollectSubCommand;
import net.sylphian.minecraft.auction.command.player.ListingsSubCommand;
import net.sylphian.minecraft.auction.command.player.SellSubCommand;
import net.sylphian.minecraft.auction.gui.AuctionBrowseMenu;
import net.sylphian.minecraft.auction.gui.CollectionMenu;
import net.sylphian.minecraft.auction.gui.MyListingsMenu;
import net.sylphian.minecraft.auction.model.BrowseSort;
import net.sylphian.minecraft.auction.db.api.IAuctionListingRepository;
import net.sylphian.minecraft.auction.service.AuctionService;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;
import java.util.function.Consumer;

import static net.sylphian.minecraft.auction.command.AuctionCommandContext.MINI;

/** Builds and registers the {@code /ah} command tree from its subcommand branches. */
public final class AuctionCommand {

    private static final String PERMISSION = "sylphian.auction.use";
    private static final String ADMIN_PERMISSION = "sylphian.auction.admin";

    private final AuctionCommandContext ctx;
    private final List<SubCommand> playerCommands;
    private final List<SubCommand> adminCommands;

    public AuctionCommand(AuctionService service, IAuctionListingRepository listings,
                          AuctionBrowseMenu browseMenu, MyListingsMenu myListingsMenu, CollectionMenu collectionMenu,
                          JavaPlugin plugin, Consumer<CommandSender> reloadAction) {
        this.ctx = new AuctionCommandContext(service, listings, browseMenu, myListingsMenu, collectionMenu, plugin);
        this.playerCommands = List.of(
                new BrowseSubCommand(ctx),
                new SellSubCommand(ctx),
                new ListingsSubCommand(ctx),
                new CollectSubCommand(ctx));
        this.adminCommands = List.of(
                new ReloadSubCommand(reloadAction),
                new RemoveSubCommand(ctx),
                new PlayerListingsSubCommand(ctx));
    }

    /** Builds the {@code /ah} tree with every branch and registers it with the CommandAPI. */
    public void register() {
        CommandTree tree = new CommandTree("ah")
                .withAliases("auction")
                .withPermission(PERMISSION)
                .withShortDescription("Use the auction house.")
                .executesPlayer((Player player, CommandArguments _) -> ctx.browseMenu().open(player, 0, BrowseSort.NEWEST));

        for (SubCommand sub : playerCommands) {
            tree.then(sub.branch());
        }

        LiteralArgument admin = new LiteralArgument("admin");
        admin.withPermission(ADMIN_PERMISSION)
                .executes((CommandSender sender, CommandArguments _) ->
                        sender.sendMessage(MINI.deserialize("<yellow>/ah admin reload | remove <id> | listings <player>")));
        for (SubCommand sub : adminCommands) {
            admin.then(sub.branch());
        }
        tree.then(admin);

        tree.register();
    }
}
