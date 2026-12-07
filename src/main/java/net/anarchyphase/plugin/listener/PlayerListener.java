package net.anarchyphase.plugin.listener;

import io.papermc.paper.event.player.AsyncChatEvent;
import net.anarchyphase.plugin.TeamActions;
import net.anarchyphase.plugin.nametag.TeamColorService;
import net.anarchyphase.plugin.team.Team;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerCommandSendEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

public final class PlayerListener implements Listener {

    private static final Set<String> VANILLA_TEAM_MSG = Set.of("teammsg", "tm", "minecraft:teammsg", "minecraft:tm");

    private final TeamActions actions;
    private final TeamColorService colors;

    public PlayerListener(TeamActions actions, TeamColorService colors) {
        this.actions = actions;
        this.colors = colors;
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        colors.refreshLater(affected(event.getPlayer()), 1500);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        actions.forget(player.getUniqueId());
        colors.forget(player.getUniqueId());
        Set<UUID> others = affected(player);
        others.remove(player.getUniqueId());
        colors.refreshLater(others, 500);
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onChat(AsyncChatEvent event) {
        Player player = event.getPlayer();
        if (!actions.isTeamChatToggled(player.getUniqueId())) return;
        if (actions.teams().teamOf(player.getUniqueId()) == null) {
            actions.forget(player.getUniqueId());
            return;
        }
        event.setCancelled(true);
        actions.teamChat(player, PlainTextComponentSerializer.plainText().serialize(event.message()));
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onCommand(PlayerCommandPreprocessEvent event) {
        String message = event.getMessage();
        int space = message.indexOf(' ');
        String label = (space < 0 ? message.substring(1) : message.substring(1, space)).toLowerCase(Locale.ROOT);
        if (!VANILLA_TEAM_MSG.contains(label)) return;
        event.setMessage("/tc" + (space < 0 ? "" : message.substring(space)));
    }

    @EventHandler
    public void onCommandList(PlayerCommandSendEvent event) {
        event.getCommands().removeAll(VANILLA_TEAM_MSG);
    }

    private Set<UUID> affected(Player player) {
        Set<UUID> result = new LinkedHashSet<>();
        result.add(player.getUniqueId());
        Team team = actions.teams().teamOf(player.getUniqueId());
        if (team != null) result.addAll(team.members());
        return result;
    }
}
