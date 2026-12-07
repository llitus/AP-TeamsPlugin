package net.anarchyphase.plugin.team;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class InviteManager {

    private final long expireMillis;

    private final Map<UUID, Map<UUID, Long>> invites = new HashMap<>();

    public InviteManager(long expireMillis) {
        this.expireMillis = expireMillis;
    }

    public long expireMillis() {
        return expireMillis;
    }

    public synchronized boolean add(UUID invitee, Team team) {
        Map<UUID, Long> byTeam = invites.computeIfAbsent(invitee, k -> new HashMap<>());
        Long existing = byTeam.get(team.id());
        long now = System.currentTimeMillis();
        if (existing != null && existing > now) return false;
        byTeam.put(team.id(), now + expireMillis);
        return true;
    }

    public synchronized boolean consume(UUID invitee, Team team) {
        Map<UUID, Long> byTeam = invites.get(invitee);
        if (byTeam == null) return false;
        Long expiry = byTeam.remove(team.id());
        if (byTeam.isEmpty()) invites.remove(invitee);
        return expiry != null && expiry > System.currentTimeMillis();
    }

    public synchronized boolean has(UUID invitee, Team team) {
        Map<UUID, Long> byTeam = invites.get(invitee);
        if (byTeam == null) return false;
        Long expiry = byTeam.get(team.id());
        return expiry != null && expiry > System.currentTimeMillis();
    }

    public synchronized List<UUID> pendingFor(UUID invitee) {
        Map<UUID, Long> byTeam = invites.get(invitee);
        if (byTeam == null) return List.of();
        long now = System.currentTimeMillis();
        List<UUID> result = new ArrayList<>();
        byTeam.forEach((teamId, expiry) -> {
            if (expiry > now) result.add(teamId);
        });
        return result;
    }

    public synchronized void clearPlayer(UUID invitee) {
        invites.remove(invitee);
    }

    public synchronized void purgeExpired() {
        long now = System.currentTimeMillis();
        invites.values().forEach(byTeam -> byTeam.values().removeIf(expiry -> expiry <= now));
        invites.values().removeIf(Map::isEmpty);
    }
}
