package net.anarchyphase.plugin;

import net.anarchyphase.plugin.team.InviteManager;
import net.anarchyphase.plugin.team.Team;
import net.anarchyphase.plugin.team.TeamColor;
import net.anarchyphase.plugin.team.TeamException;
import net.anarchyphase.plugin.team.TeamManager;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class TeamActions {

    public record Outcome(boolean ok, Component message) {
        static Outcome ok(String text) {
            return new Outcome(true, Msg.success(text));
        }

        static Outcome ok(Component text) {
            return new Outcome(true, Msg.info(text));
        }

        static Outcome fail(String text) {
            return new Outcome(false, Msg.error(text));
        }
    }

    private final TeamManager teams;
    private final InviteManager invites;
    private final Set<UUID> teamChatToggled = ConcurrentHashMap.newKeySet();

    public TeamActions(TeamManager teams, InviteManager invites) {
        this.teams = teams;
        this.invites = invites;
    }

    public TeamManager teams() {
        return teams;
    }

    public InviteManager invites() {
        return invites;
    }

    public static Component label(Team team) {
        return Component.text(nameOf(team.owner()) + "'s team", team.color().textColor());
    }

    public void expireTeams() {
        for (Team team : teams.expireDue(System.currentTimeMillis())) {
            Component message = Msg.info(Component.text("Your team ").append(label(team))
                    .append(Component.text(" has expired and was deleted.")));
            for (UUID member : team.members()) {
                teamChatToggled.remove(member);
                Player online = Bukkit.getPlayer(member);
                if (online != null) online.sendMessage(message);
            }
        }
    }

    public String remainingTime(Team team) {
        long expiresAt = teams.expiresAt(team);
        if (expiresAt == Long.MAX_VALUE) return null;
        long minutes = Math.max(0, (expiresAt - System.currentTimeMillis()) / 60_000);
        return minutes >= 60 ? (minutes / 60) + "h " + (minutes % 60) + "m" : minutes + "m";
    }

    public Outcome create(Player player, String colorId) {
        TeamColor color = TeamColor.fromId(colorId);
        if (color == null) return Outcome.fail("Unknown color. Pick one of the 16 Minecraft colors.");
        try {
            Team team = teams.create(player.getUniqueId(), color);
            invites.clearPlayer(player.getUniqueId());
            return Outcome.ok(Component.text("Team created! Your team color is ")
                    .append(Component.text(team.color().displayName(), team.color().textColor()))
                    .append(Component.text(".")));
        } catch (TeamException e) {
            return Outcome.fail(e.getMessage());
        }
    }

    public Outcome recolor(Player player, String colorId) {
        TeamColor color = TeamColor.fromId(colorId);
        if (color == null) return Outcome.fail("Unknown color.");
        try {
            Team team = teams.recolor(player.getUniqueId(), color);
            Component colorName = Component.text(color.displayName(), color.textColor());
            broadcast(team, player.getUniqueId(), Msg.info(Component.text(player.getName() + " changed the team color to ")
                    .append(colorName).append(Component.text("."))));
            return Outcome.ok(Component.text("Team color changed to ").append(colorName).append(Component.text(".")));
        } catch (TeamException e) {
            return Outcome.fail(e.getMessage());
        }
    }

    public Outcome leave(Player player) {
        Team before = teams.teamOf(player.getUniqueId());
        boolean wasOwner = before != null && before.isOwner(player.getUniqueId());
        try {
            Team team = teams.leave(player.getUniqueId());
            teamChatToggled.remove(player.getUniqueId());
            if (team.size() > 0) {
                broadcast(team, null, Msg.info(player.getName() + " left the team."));
                if (wasOwner) {
                    broadcast(team, null, Msg.info(nameOf(team.owner()) + " is now the team owner."));
                }
            }
            return Outcome.ok("You left the team.");
        } catch (TeamException e) {
            return Outcome.fail(e.getMessage());
        }
    }

    public Outcome disband(Player player) {
        try {
            Set<UUID> former = teams.disband(player.getUniqueId());
            for (UUID member : former) {
                teamChatToggled.remove(member);
                if (member.equals(player.getUniqueId())) continue;
                Player online = Bukkit.getPlayer(member);
                if (online != null) online.sendMessage(Msg.info("Your team was deleted by " + player.getName() + "."));
            }
            return Outcome.ok("Team deleted");
        } catch (TeamException e) {
            return Outcome.fail(e.getMessage());
        }
    }

    public Outcome kick(Player player, UUID target) {
        try {
            Team team = teams.kick(player.getUniqueId(), target);
            teamChatToggled.remove(target);
            Player kicked = Bukkit.getPlayer(target);
            if (kicked != null) kicked.sendMessage(Msg.info(Component.text("You got kicked from")
                    .append(label(team)).append(Component.text("."))));
            broadcast(team, player.getUniqueId(), Msg.info(nameOf(target) + " was removed from the team"));
            return Outcome.ok(nameOf(target) + " was removed from the team");
        } catch (TeamException e) {
            return Outcome.fail(e.getMessage());
        }
    }

    public Outcome transfer(Player player, UUID target) {
        try {
            Team team = teams.transfer(player.getUniqueId(), target);
            broadcast(team, player.getUniqueId(), Msg.info(nameOf(target) + " is now the owner"));
            return Outcome.ok(nameOf(target) + " is now the owner");
        } catch (TeamException e) {
            return Outcome.fail(e.getMessage());
        }
    }

    public Outcome invite(Player player, Player target) {
        Team team = teams.teamOf(player.getUniqueId());
        if (team == null) return Outcome.fail("Create a team first.");
        if (!team.isOwner(player.getUniqueId())) return Outcome.fail("Only the team owner can invite players");
        if (target == null || !target.isOnline() || !player.canSee(target)) return Outcome.fail("That player is not online");
        if (target.equals(player)) return Outcome.fail("You cannot invite yourself.");
        if (team.isMember(target.getUniqueId())) return Outcome.fail(target.getName() + " is already in your team");
        if (team.size() >= teams.settings().maxMembers()) {
            return Outcome.fail("Your team is full (" + teams.settings().maxMembers() + " members)");
        }
        if (!invites.add(target.getUniqueId(), team)) return Outcome.fail(target.getName() + " already was invited");
        sendInvite(player, target, team);
        return Outcome.ok("Invite sent to " + target.getName() + ".");
    }

    public Outcome inviteLastTeam(Player player) {
        Team team = teams.teamOf(player.getUniqueId());
        if (team == null) return Outcome.fail("Create a team first.");
        if (!team.isOwner(player.getUniqueId())) return Outcome.fail("Only the team owner can invite players.");
        List<UUID> last = teams.lastTeamMembers(player.getUniqueId());
        if (last.isEmpty()) return Outcome.fail("You have no previous team.");
        int sent = 0;
        for (UUID uuid : last) {
            Player target = Bukkit.getPlayer(uuid);
            if (target == null || !player.canSee(target) || team.isMember(uuid)) continue;
            if (team.size() >= teams.settings().maxMembers()) break;
            if (invites.add(uuid, team)) {
                sendInvite(player, target, team);
                sent++;
            }
        }
        return sent == 0
                ? Outcome.fail("Nobody from your last team is online (or they are already invited).")
                : Outcome.ok("Sent " + sent + " invite" + (sent == 1 ? "" : "s") + " to your last team.");
    }

    public Outcome inviteClaim(Player player) {
        return Outcome.fail("Inviting everyone in your claim is coming soon.");
    }

    public Outcome accept(Player player, String ownerName) {
        Team team = resolveInvite(player, ownerName);
        if (team == null) return Outcome.fail("You have no pending invite from that player (it may have expired).");
        if (!invites.consume(player.getUniqueId(), team)) return Outcome.fail("That invite has expired.");
        try {
            teams.join(team, player.getUniqueId());
        } catch (TeamException e) {
            return Outcome.fail(e.getMessage());
        }
        invites.clearPlayer(player.getUniqueId());
        broadcast(team, player.getUniqueId(), Msg.success(player.getName() + " joined the team!"));
        return Outcome.ok(Component.text("You joined ").append(label(team)).append(Component.text("!")));
    }

    public Outcome deny(Player player, String ownerName) {
        Team team = resolveInvite(player, ownerName);
        if (team == null || !invites.consume(player.getUniqueId(), team)) return Outcome.fail("You have no pending invite from that player.");
        Player owner = Bukkit.getPlayer(team.owner());
        if (owner != null) owner.sendMessage(Msg.info(player.getName() + " declined your team invite."));
        return Outcome.ok("Invite declined.");
    }

    public List<String> pendingInviters(UUID player) {
        return invites.pendingFor(player).stream()
                .map(teams::teamById)
                .filter(team -> team != null)
                .map(team -> nameOf(team.owner()))
                .toList();
    }

    private Team resolveInvite(Player player, String ownerName) {
        List<UUID> pending = invites.pendingFor(player.getUniqueId());
        if (ownerName == null || ownerName.isBlank()) {
            return pending.size() == 1 ? teams.teamById(pending.getFirst()) : null;
        }
        for (UUID teamId : pending) {
            Team team = teams.teamById(teamId);
            if (team != null && nameOf(team.owner()).equalsIgnoreCase(ownerName.trim())) return team;
        }
        return null;
    }

    private void sendInvite(Player inviter, Player target, Team team) {
        String owner = nameOf(team.owner());
        long seconds = invites.expireMillis() / 1000;
        if (Bedrock.is(target)) {
            target.sendMessage(Msg.info(Component.text(inviter.getName() + " invited you to join ")
                    .append(label(team)).append(Component.text(". Type "))
                    .append(Component.text("/team accept " + owner, NamedTextColor.GREEN))
                    .append(Component.text(" or "))
                    .append(Component.text("/team deny " + owner, NamedTextColor.RED))
                    .append(Component.text(" (expires in " + seconds + "s)", NamedTextColor.DARK_GRAY))));
            return;
        }
        target.sendMessage(Msg.info(Component.text(inviter.getName() + " invited you to join ")
                .append(label(team)).append(Component.text(". "))
                .append(Component.text("[Accept]", NamedTextColor.GREEN, TextDecoration.BOLD)
                        .clickEvent(ClickEvent.runCommand("/team accept " + owner))
                        .hoverEvent(HoverEvent.showText(Component.text("Join " + owner + "'s team"))))
                .append(Component.space())
                .append(Component.text("[Decline]", NamedTextColor.RED, TextDecoration.BOLD)
                        .clickEvent(ClickEvent.runCommand("/team deny " + owner))
                        .hoverEvent(HoverEvent.showText(Component.text("Decline the invite"))))
                .append(Component.text(" (expires in " + seconds + "s)", NamedTextColor.DARK_GRAY))));
    }

    public Outcome teamChat(Player player, String message) {
        Team team = teams.teamOf(player.getUniqueId());
        if (team == null) return Outcome.fail("You are not in a team.");
        Component line = Component.text()
                .append(Component.text("[Team] ", team.color().textColor()))
                .append(Component.text(player.getName(), NamedTextColor.WHITE))
                .append(Component.text(": ", NamedTextColor.DARK_GRAY))
                .append(Component.text(message, NamedTextColor.GRAY))
                .build();
        for (UUID member : team.members()) {
            Player online = Bukkit.getPlayer(member);
            if (online != null) online.sendMessage(line);
        }
        Bukkit.getConsoleSender().sendMessage(Component.text("[TeamChat " + nameOf(team.owner()) + "] ").append(line));
        return new Outcome(true, Component.empty());
    }

    public boolean isTeamChatToggled(UUID player) {
        return teamChatToggled.contains(player);
    }

    public Outcome toggleTeamChat(Player player) {
        if (teams.teamOf(player.getUniqueId()) == null) return Outcome.fail("You are not in a team.");
        if (teamChatToggled.remove(player.getUniqueId())) return Outcome.ok("Team chat off. Your messages go to public chat.");
        teamChatToggled.add(player.getUniqueId());
        return Outcome.ok("Team chat on. Your messages only go to your team.");
    }

    public void forget(UUID player) {
        teamChatToggled.remove(player);
    }

    private void broadcast(Team team, UUID except, Component message) {
        for (UUID member : team.members()) {
            if (member.equals(except)) continue;
            Player online = Bukkit.getPlayer(member);
            if (online != null) online.sendMessage(message);
        }
    }

    public static String nameOf(UUID uuid) {
        Player online = Bukkit.getPlayer(uuid);
        if (online != null) return online.getName();
        OfflinePlayer offline = Bukkit.getOfflinePlayer(uuid);
        return offline.getName() != null ? offline.getName() : uuid.toString().substring(0, 8);
    }
}
