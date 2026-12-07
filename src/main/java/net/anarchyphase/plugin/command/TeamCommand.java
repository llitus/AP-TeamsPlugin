package net.anarchyphase.plugin.command;

import net.anarchyphase.plugin.Bedrock;
import net.anarchyphase.plugin.Msg;
import net.anarchyphase.plugin.TeamActions;
import net.anarchyphase.plugin.menu.TeamMenus;
import net.anarchyphase.plugin.team.Team;
import net.anarchyphase.plugin.team.TeamColor;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

public final class TeamCommand implements TabExecutor {

    private static final List<String> SUBCOMMANDS = List.of(
            "create", "invite", "invitelast", "accept", "deny", "leave", "kick", "transfer", "disband",
            "color", "info", "chat", "help");

    private final TeamActions actions;
    private final TeamMenus menus;

    public TeamCommand(TeamActions actions, TeamMenus menus) {
        this.actions = actions;
        this.menus = menus;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label,
                             @NotNull String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(Msg.error("Was bist du?"));
            return true;
        }
        boolean bedrock = Bedrock.is(player);
        if (args.length == 0) {
            if (!bedrock) {
                menus.openMain(player, null);
                return true;
            }
            if (actions.teams().teamOf(player.getUniqueId()) != null) player.sendMessage(info(player).message());
            player.sendMessage(help(true).message());
            return true;
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        TeamActions.Outcome outcome = switch (sub) {
            case "create" -> args.length < 2 ? usage("/team create <color>") : actions.create(player, args[1]);
            case "invite" -> args.length < 2 ? usage("/team invite <player>")
                    : actions.invite(player, Bukkit.getPlayerExact(args[1]));
            case "invitelast" -> actions.inviteLastTeam(player);
            case "accept" -> actions.accept(player, args.length > 1 ? args[1] : null);
            case "deny" -> actions.deny(player, args.length > 1 ? args[1] : null);
            case "leave" -> actions.leave(player);
            case "kick" -> args.length < 2 ? usage("/team kick <player>") : withMember(player, args[1], true);
            case "transfer" -> args.length < 2 ? usage("/team transfer <player>") : withMember(player, args[1], false);
            case "disband" -> args.length < 2 || !args[1].equalsIgnoreCase("confirm")
                    ? usage("/team disband confirm") : actions.disband(player);
            case "color" -> args.length < 2 ? usage("/team color <color>") : actions.recolor(player, args[1]);
            case "info" -> info(player);
            case "chat" -> actions.toggleTeamChat(player);
            default -> help(bedrock);
        };
        if (outcome != null && !outcome.message().equals(Component.empty())) player.sendMessage(outcome.message());
        return true;
    }

    private TeamActions.Outcome withMember(Player player, String name, boolean kick) {
        Team team = actions.teams().teamOf(player.getUniqueId());
        if (team == null) return new TeamActions.Outcome(false, Msg.error("You are not in a team."));
        UUID target = null;
        for (UUID member : team.members()) {
            if (TeamActions.nameOf(member).equalsIgnoreCase(name)) target = member;
        }
        if (target == null) return new TeamActions.Outcome(false, Msg.error(name + " is not in your team."));
        return kick ? actions.kick(player, target) : actions.transfer(player, target);
    }

    private TeamActions.Outcome info(Player player) {
        Team team = actions.teams().teamOf(player.getUniqueId());
        if (team == null) return new TeamActions.Outcome(false, Msg.error("You are not in a team."));
        var builder = Component.text().append(Msg.info(TeamActions.label(team)
                .append(Component.text(" (" + team.size() + "/" + actions.teams().settings().maxMembers() + ")", NamedTextColor.GRAY))));
        String remaining = actions.remainingTime(team);
        if (remaining != null) {
            builder.append(Component.newline()).append(Component.text(" Expires in " + remaining, NamedTextColor.YELLOW));
        }
        for (UUID member : team.members()) {
            boolean online = Bukkit.getPlayer(member) != null;
            builder.append(Component.newline())
                    .append(Component.text(online ? " ● " : " ○ ", online ? NamedTextColor.GREEN : NamedTextColor.DARK_GRAY))
                    .append(Component.text(TeamActions.nameOf(member), NamedTextColor.WHITE))
                    .append(team.isOwner(member) ? Component.text(" (owner)", NamedTextColor.GOLD) : Component.empty());
        }
        return new TeamActions.Outcome(true, builder.build());
    }

    private static TeamActions.Outcome usage(String usage) {
        return new TeamActions.Outcome(false, Msg.error("Usage: " + usage));
    }

    private static TeamActions.Outcome help(boolean bedrock) {
        String colors = String.join(", ", Arrays.stream(TeamColor.values()).map(TeamColor::id).toList());
        return new TeamActions.Outcome(true, Msg.info(Component.text(String.join("\n",
                bedrock ? "Colors: " + colors : "/team - open the team menu",
                "/team create <color>  |  /team color <color>",
                "/team invite <player>  |  /team invitelast",
                "/team accept [player]  |  /team deny [player]",
                "/team leave  |  /team kick <player>  |  /team transfer <player>",
                "/team disband confirm  |  /team info",
                "/tc <message> - team chat  |  /tc - toggle team chat"))));
    }

    @Override
    public List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command, @NotNull String alias,
                                      @NotNull String[] args) {
        if (!(sender instanceof Player player)) return List.of();
        if (args.length == 1) return filter(SUBCOMMANDS, args[0]);
        if (args.length != 2) return List.of();
        String sub = args[0].toLowerCase(Locale.ROOT);
        Team team = actions.teams().teamOf(player.getUniqueId());
        return switch (sub) {
            case "invite" -> {
                List<String> names = new ArrayList<>();
                for (Player online : Bukkit.getOnlinePlayers()) {
                    if (!online.equals(player) && player.canSee(online)) names.add(online.getName());
                }
                yield filter(names, args[1]);
            }
            case "kick", "transfer" -> team == null ? List.of()
                    : filter(team.members().stream().filter(u -> !u.equals(player.getUniqueId()))
                    .map(TeamActions::nameOf).toList(), args[1]);
            case "accept", "deny" -> filter(actions.pendingInviters(player.getUniqueId()), args[1]);
            case "create", "color" -> filter(Arrays.stream(TeamColor.values()).map(TeamColor::id).toList(), args[1]);
            case "disband" -> filter(List.of("confirm"), args[1]);
            default -> List.of();
        };
    }

    private static List<String> filter(List<String> options, String prefix) {
        String lower = prefix.toLowerCase(Locale.ROOT);
        return options.stream().filter(o -> o.toLowerCase(Locale.ROOT).startsWith(lower)).toList();
    }
}
