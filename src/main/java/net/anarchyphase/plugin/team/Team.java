package net.anarchyphase.plugin.team;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;

public final class Team {

    private final UUID id;
    private final long createdAt;
    private volatile TeamColor color;
    private volatile UUID owner;

    private final Set<UUID> members = Collections.synchronizedSet(new LinkedHashSet<>());

    Team(UUID id, TeamColor color, UUID owner, long createdAt) {
        this.id = id;
        this.color = color;
        this.owner = owner;
        this.createdAt = createdAt;
        this.members.add(owner);
    }

    public UUID id() {
        return id;
    }

    public TeamColor color() {
        return color;
    }

    public UUID owner() {
        return owner;
    }

    public long createdAt() {
        return createdAt;
    }

    public boolean isOwner(UUID player) {
        return owner.equals(player);
    }

    public boolean isMember(UUID player) {
        return members.contains(player);
    }

    public int size() {
        return members.size();
    }

    public Set<UUID> members() {
        synchronized (members) {
            return new LinkedHashSet<>(members);
        }
    }

    void setColor(TeamColor color) {
        this.color = color;
    }

    void setOwner(UUID owner) {
        this.owner = owner;
    }

    void addMember(UUID player) {
        members.add(player);
    }

    void removeMember(UUID player) {
        members.remove(player);
    }
}
