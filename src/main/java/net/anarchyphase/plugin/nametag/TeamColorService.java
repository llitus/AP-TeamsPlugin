package net.anarchyphase.plugin.nametag;

import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.event.PacketListener;
import com.github.retrooper.packetevents.event.PacketListenerCommon;
import com.github.retrooper.packetevents.event.PacketListenerPriority;
import com.github.retrooper.packetevents.event.PacketSendEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.player.User;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerTeams;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerTeams.CollisionRule;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerTeams.NameTagVisibility;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerTeams.OptionData;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerTeams.ScoreBoardTeamInfo;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerTeams.TeamMode;
import net.anarchyphase.plugin.team.Team;
import net.anarchyphase.plugin.team.TeamManager;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

public final class TeamColorService implements PacketListener {

    private static final String OWN_PREFIX = "apt_";

    private final Plugin plugin;
    private final TeamManager teams;
    private final Map<UUID, ViewerState> viewers = new ConcurrentHashMap<>();
    private final Set<UUID> pending = ConcurrentHashMap.newKeySet();
    private PacketListenerCommon registration;

    private static final class ExternalTeam {
        private ScoreBoardTeamInfo info;
        private final Set<String> entries = new HashSet<>();
        private NamedTextColor sentColor;
    }

    private static final class ViewerState {
        private final Map<String, ExternalTeam> external = new HashMap<>();
        private final Map<String, String> entryTeam = new HashMap<>();
        private final Map<String, NamedTextColor> own = new HashMap<>();
    }

    public TeamColorService(Plugin plugin, TeamManager teams) {
        this.plugin = plugin;
        this.teams = teams;
    }

    public void register() {
        registration = PacketEvents.getAPI().getEventManager().registerListener(this, PacketListenerPriority.NORMAL);
    }

    public void shutdown() {
        if (registration != null) PacketEvents.getAPI().getEventManager().unregisterListener(registration);
        for (Player viewer : Bukkit.getOnlinePlayers()) {
            ViewerState state = viewers.get(viewer.getUniqueId());
            if (state == null) continue;
            List<WrapperPlayServerTeams> out = new ArrayList<>();
            synchronized (state) {
                state.external.forEach((name, team) -> {
                    if (team.info != null && team.sentColor != null && team.sentColor != team.info.getColor()) {
                        out.add(new WrapperPlayServerTeams(name, TeamMode.UPDATE, team.info, List.<String>of()));
                    }
                });
                state.own.keySet().forEach(entry -> out.add(removeOwn(entry)));
            }
            send(viewer, out);
        }
        viewers.clear();
    }

    public void forget(UUID viewer) {
        viewers.remove(viewer);
    }

    public void refreshLater(Collection<UUID> players, long delayMillis) {
        List<UUID> queued = new ArrayList<>();
        for (UUID id : players) {
            if (pending.add(id)) queued.add(id);
        }
        if (queued.isEmpty()) return;
        Runnable run = () -> queued.forEach(id -> {
            pending.remove(id);
            refresh(id);
        });
        if (delayMillis <= 0) {
            Bukkit.getAsyncScheduler().runNow(plugin, task -> run.run());
        } else {
            Bukkit.getAsyncScheduler().runDelayed(plugin, task -> run.run(), delayMillis, TimeUnit.MILLISECONDS);
        }
    }

    public void refresh(UUID viewerId) {
        Player viewer = Bukkit.getPlayer(viewerId);
        if (viewer == null || !viewer.isOnline()) return;
        ViewerState state = viewers.computeIfAbsent(viewerId, k -> new ViewerState());
        Team viewerTeam = teams.teamOf(viewerId);
        List<WrapperPlayServerTeams> out = new ArrayList<>();
        synchronized (state) {
            state.external.forEach((name, team) -> {
                if (team.info == null) return;
                NamedTextColor desired = desiredColor(viewerTeam, team);
                NamedTextColor current = team.sentColor != null ? team.sentColor : team.info.getColor();
                if (!Objects.equals(desired, current)) {
                    out.add(new WrapperPlayServerTeams(name, TeamMode.UPDATE, withColor(team.info, desired), List.<String>of()));
                    team.sentColor = desired;
                }
            });

            Map<String, NamedTextColor> wanted = new HashMap<>();
            if (viewerTeam != null) {
                for (UUID member : viewerTeam.members()) {
                    Player online = Bukkit.getPlayer(member);
                    if (online != null && !state.entryTeam.containsKey(online.getName())) {
                        wanted.put(online.getName(), viewerTeam.color().textColor());
                    }
                }
            }
            for (String entry : new ArrayList<>(state.own.keySet())) {
                if (!wanted.containsKey(entry)) {
                    out.add(removeOwn(entry));
                    state.own.remove(entry);
                }
            }
            wanted.forEach((entry, color) -> {
                NamedTextColor existing = state.own.get(entry);
                if (existing == null) {
                    out.add(new WrapperPlayServerTeams(OWN_PREFIX + entry, TeamMode.CREATE, ownInfo(color), List.of(entry)));
                } else if (existing != color) {
                    out.add(new WrapperPlayServerTeams(OWN_PREFIX + entry, TeamMode.UPDATE, ownInfo(color), List.<String>of()));
                }
                state.own.put(entry, color);
            });
        }
        send(viewer, out);
    }

    @Override
    public void onPacketSend(PacketSendEvent event) {
        if (event.getPacketType() != PacketType.Play.Server.TEAMS) return;
        Object rawPlayer = event.getPlayer();
        if (!(rawPlayer instanceof Player viewer)) return;
        WrapperPlayServerTeams packet = new WrapperPlayServerTeams(event);
        String name = packet.getTeamName();
        if (name.startsWith(OWN_PREFIX)) return;

        ViewerState state = viewers.computeIfAbsent(viewer.getUniqueId(), k -> new ViewerState());
        Team viewerTeam = teams.teamOf(viewer.getUniqueId());
        boolean needsRefresh = false;
        synchronized (state) {
            switch (packet.getTeamMode()) {
                case CREATE -> {
                    ExternalTeam team = new ExternalTeam();
                    team.info = packet.getTeamInfo().map(TeamColorService::copy).orElse(null);
                    state.external.put(name, team);
                    needsRefresh = addEntries(state, name, team, packet.getPlayers());
                    rewriteColor(event, packet, viewerTeam, team);
                }
                case UPDATE -> {
                    ExternalTeam team = state.external.computeIfAbsent(name, k -> new ExternalTeam());
                    team.info = packet.getTeamInfo().map(TeamColorService::copy).orElse(team.info);
                    team.sentColor = null;
                    rewriteColor(event, packet, viewerTeam, team);
                }
                case REMOVE -> {
                    ExternalTeam team = state.external.remove(name);
                    if (team != null) {
                        for (String entry : team.entries) state.entryTeam.remove(entry, name);
                    }
                    needsRefresh = true;
                }
                case ADD_ENTITIES -> {
                    ExternalTeam team = state.external.computeIfAbsent(name, k -> new ExternalTeam());
                    addEntries(state, name, team, packet.getPlayers());
                    needsRefresh = true;
                }
                case REMOVE_ENTITIES -> {
                    ExternalTeam team = state.external.get(name);
                    for (String entry : packet.getPlayers()) {
                        if (team != null) team.entries.remove(entry);
                        state.entryTeam.remove(entry, name);
                    }
                    needsRefresh = true;
                }
            }
            if (viewerTeam == null && state.own.isEmpty()) needsRefresh = false;
        }
        if (needsRefresh) refreshLater(List.of(viewer.getUniqueId()), 50);
    }

    private boolean addEntries(ViewerState state, String name, ExternalTeam team, Collection<String> entries) {
        boolean ownMoved = false;
        for (String entry : entries) {
            String previous = state.entryTeam.put(entry, name);
            if (previous != null && !previous.equals(name)) {
                ExternalTeam old = state.external.get(previous);
                if (old != null) old.entries.remove(entry);
            }
            team.entries.add(entry);
            if (state.own.remove(entry) != null) ownMoved = true;
        }
        return ownMoved;
    }

    private void rewriteColor(PacketSendEvent event, WrapperPlayServerTeams packet, Team viewerTeam, ExternalTeam team) {
        if (team.info == null) return;
        NamedTextColor desired = desiredColor(viewerTeam, team);
        team.sentColor = desired;
        if (Objects.equals(desired, team.info.getColor())) return;
        packet.setTeamInfo(withColor(team.info, desired));
        event.markForReEncode(true);
    }

    private NamedTextColor desiredColor(Team viewerTeam, ExternalTeam team) {
        NamedTextColor original = team.info.getColor();
        if (viewerTeam == null || team.entries.isEmpty()) return original;
        for (String entry : team.entries) {
            Player player = Bukkit.getPlayerExact(entry);
            if (player == null || !viewerTeam.isMember(player.getUniqueId())) return original;
        }
        return viewerTeam.color().textColor();
    }

    private void send(Player viewer, List<WrapperPlayServerTeams> packets) {
        if (packets.isEmpty() || !viewer.isOnline()) return;
        User user = PacketEvents.getAPI().getPlayerManager().getUser(viewer);
        if (user == null || user.getChannel() == null) return;
        try {
            for (WrapperPlayServerTeams packet : packets) {
                user.sendPacketSilently(packet);
            }
        } catch (RuntimeException ignored) {
        }
    }

    private static WrapperPlayServerTeams removeOwn(String entry) {
        return new WrapperPlayServerTeams(OWN_PREFIX + entry, TeamMode.REMOVE, Optional.<ScoreBoardTeamInfo>empty(), List.<String>of());
    }

    private static ScoreBoardTeamInfo ownInfo(NamedTextColor color) {
        return new ScoreBoardTeamInfo(Component.empty(), Component.empty(), Component.empty(),
                NameTagVisibility.ALWAYS, CollisionRule.ALWAYS, color, OptionData.NONE);
    }

    private static ScoreBoardTeamInfo copy(ScoreBoardTeamInfo info) {
        return withColor(info, info.getColor());
    }

    private static ScoreBoardTeamInfo withColor(ScoreBoardTeamInfo info, NamedTextColor color) {
        return new ScoreBoardTeamInfo(info.getDisplayName(), info.getPrefix(), info.getSuffix(),
                info.getTagVisibility(), info.getCollisionRule(), color, info.getOptionData());
    }
}
