package net.anarchyphase.plugin.command;

import net.anarchyphase.plugin.Msg;
import net.anarchyphase.plugin.TeamActions;
import net.kyori.adventure.text.Component;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

public final class TeamChatCommand implements CommandExecutor {

    private final TeamActions actions;

    public TeamChatCommand(TeamActions actions) {
        this.actions = actions;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label,
                             @NotNull String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(Msg.error("Only players can use this command."));
            return true;
        }
        TeamActions.Outcome outcome = args.length == 0
                ? actions.toggleTeamChat(player)
                : actions.teamChat(player, String.join(" ", args));
        if (!outcome.message().equals(Component.empty())) player.sendMessage(outcome.message());
        return true;
    }
}
