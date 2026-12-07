package net.anarchyphase.plugin.team;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class TeamManager {

    public interface Hooks {
        void refreshPlayers(Collection<UUID> players);

        void markDirty();
    }

    public record Settings(int maxMembers, long lifetimeMillis) {
    }

    private final Settings settings;
    private final Hooks hooks;

    private final Map<UUID, Team> teamsById = new HashMap<>();
    private final Map<UUID, Team> teamByMember = new HashMap<>();
    private final Map<UUID, List<UUID>> lastTeamMembers = new HashMap<>();

    public TeamManager(Settings settings, Hooks hooks) {
        this.settings = settings;
        this.hooks = hooks;
    }

    public Settings settings() {
        return settings;
    }

    public synchronized Team teamOf(UUID player) {
        return teamByMember.get(player);
    }

    public synchronized Team teamById(UUID id) {
        return teamsById.get(id);
    }

    public synchronized List<Team> teams() {
        return new ArrayList<>(teamsById.values());
    }

    public synchronized boolean sameTeam(UUID a, UUID b) {
        Team team = teamByMember.get(a);
        return team != null && team == teamByMember.get(b);
    }

    public synchronized List<UUID> lastTeamMembers(UUID player) {
        return List.copyOf(lastTeamMembers.getOrDefault(player, List.of()));
    }

    public synchronized Map<UUID, List<UUID>> lastTeamSnapshot() {
        Map<UUID, List<UUID>> copy = new HashMap<>();
        lastTeamMembers.forEach((k, v) -> copy.put(k, List.copyOf(v)));
        return copy;
    }

    public Team create(UUID owner, TeamColor color) throws TeamException {
        Team team;
        synchronized (this) {
            if (teamByMember.containsKey(owner)) throw new TeamException("You are already in a team.");
            if (color == null) throw new TeamException("Please pick a color.");
            team = new Team(UUID.randomUUID(), color, owner, System.currentTimeMillis());
            index(team);
        }
        hooks.refreshPlayers(List.of(owner));
        hooks.markDirty();
        return team;
    }

    public Team recolor(UUID actor, TeamColor color) throws TeamException {
        Team team;
        synchronized (this) {
            team = requireOwnedTeam(actor);
            if (color == null) throw new TeamException("Unknown color.");
            team.setColor(color);
        }
        hooks.refreshPlayers(team.members());
        hooks.markDirty();
        return team;
    }

    public void join(Team team, UUID player) throws TeamException {
        synchronized (this) {
            if (teamsById.get(team.id()) != team) throw new TeamException("That team no longer exists.");
            if (teamByMember.containsKey(player)) throw new TeamException("You are already in a team. Leave it first.");
            if (team.size() >= settings.maxMembers()) throw new TeamException("That team is full (" + settings.maxMembers() + " members).");
            team.addMember(player);
            teamByMember.put(player, team);
        }
        hooks.refreshPlayers(team.members());
        hooks.markDirty();
    }

    public Team leave(UUID player) throws TeamException {
        Team team;
        synchronized (this) {
            team = teamByMember.get(player);
            if (team == null) throw new TeamException("You are not in a team.");
            rememberLastTeam(player, team);
            team.removeMember(player);
            teamByMember.remove(player);
            if (team.size() == 0) {
                teamsById.remove(team.id());
            } else if (team.isOwner(player)) {
                team.setOwner(team.members().iterator().next());
            }
        }
        hooks.refreshPlayers(with(team.members(), player));
        hooks.markDirty();
        return team;
    }

    public Team kick(UUID actor, UUID target) throws TeamException {
        Team team;
        synchronized (this) {
            team = requireOwnedTeam(actor);
            if (actor.equals(target)) throw new TeamException("You cannot kick yourself. Use leave or delete.");
            if (!team.isMember(target)) throw new TeamException("That player is not in your team.");
            rememberLastTeam(target, team);
            team.removeMember(target);
            teamByMember.remove(target);
        }
        hooks.refreshPlayers(with(team.members(), target));
        hooks.markDirty();
        return team;
    }

    public Team transfer(UUID actor, UUID target) throws TeamException {
        Team team;
        synchronized (this) {
            team = requireOwnedTeam(actor);
            if (actor.equals(target)) throw new TeamException("You already own this team.");
            if (!team.isMember(target)) throw new TeamException("That player is not in your team.");
            team.setOwner(target);
        }
        hooks.markDirty();
        return team;
    }

    public Set<UUID> disband(UUID actor) throws TeamException {
        Set<UUID> former;
        synchronized (this) {
            Team team = requireOwnedTeam(actor);
            former = team.members();
            dissolve(team);
        }
        hooks.refreshPlayers(former);
        hooks.markDirty();
        return former;
    }

    public long expiresAt(Team team) {
        return settings.lifetimeMillis() > 0 ? team.createdAt() + settings.lifetimeMillis() : Long.MAX_VALUE;
    }

    public List<Team> expireDue(long now) {
        List<Team> expired = new ArrayList<>();
        synchronized (this) {
            for (Team team : new ArrayList<>(teamsById.values())) {
                if (expiresAt(team) > now) continue;
                dissolve(team);
                expired.add(team);
            }
        }
        if (!expired.isEmpty()) {
            Set<UUID> affected = new LinkedHashSet<>();
            for (Team team : expired) affected.addAll(team.members());
            hooks.refreshPlayers(affected);
            hooks.markDirty();
        }
        return expired;
    }

    synchronized void load(Collection<Team> teams, Map<UUID, List<UUID>> lastTeams) {
        teamsById.clear();
        teamByMember.clear();
        lastTeamMembers.clear();
        for (Team team : teams) index(team);
        lastTeamMembers.putAll(lastTeams);
    }

    static Team restore(UUID id, TeamColor color, UUID owner, long createdAt, List<UUID> members) {
        Team team = new Team(id, color, owner, createdAt);
        members.forEach(team::addMember);
        return team;
    }

    private void dissolve(Team team) {
        for (UUID member : team.members()) {
            rememberLastTeam(member, team);
            teamByMember.remove(member);
        }
        teamsById.remove(team.id());
    }

    private Team requireOwnedTeam(UUID actor) throws TeamException {
        Team team = teamByMember.get(actor);
        if (team == null) throw new TeamException("You are not in a team.");
        if (!team.isOwner(actor)) throw new TeamException("Only the team owner can do that.");
        return team;
    }

    private void rememberLastTeam(UUID player, Team team) {
        List<UUID> others = new ArrayList<>(team.members());
        others.remove(player);
        if (others.isEmpty()) {
            lastTeamMembers.remove(player);
        } else {
            lastTeamMembers.put(player, others);
        }
    }

    private void index(Team team) {
        teamsById.put(team.id(), team);
        for (UUID member : team.members()) teamByMember.put(member, team);
    }

    private static Set<UUID> with(Set<UUID> members, UUID extra) {
        Set<UUID> all = new LinkedHashSet<>(members);
        all.add(extra);
        return all;
    }
}
