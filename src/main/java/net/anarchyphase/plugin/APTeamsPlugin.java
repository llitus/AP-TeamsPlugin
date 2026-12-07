package net.anarchyphase.plugin;

import net.anarchyphase.plugin.command.TeamChatCommand;
import net.anarchyphase.plugin.command.TeamCommand;
import net.anarchyphase.plugin.listener.PlayerListener;
import net.anarchyphase.plugin.menu.TeamMenus;
import net.anarchyphase.plugin.nametag.TeamColorService;
import net.anarchyphase.plugin.team.InviteManager;
import net.anarchyphase.plugin.team.TeamManager;
import net.anarchyphase.plugin.team.TeamStorage;
import org.bukkit.Bukkit;
import org.bukkit.command.PluginCommand;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

public final class APTeamsPlugin extends JavaPlugin {

    private final AtomicBoolean dirty = new AtomicBoolean(false);
    private TeamManager teams;
    private TeamStorage storage;
    private TeamColorService colors;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        FileConfiguration config = getConfig();

        TeamManager.Settings settings = new TeamManager.Settings(
                Math.max(2, config.getInt("team.max-members", 10)),
                TimeUnit.MINUTES.toMillis(Math.max(0, Math.round(config.getDouble("team.lifetime-hours", 12) * 60))));

        teams = new TeamManager(settings, new TeamManager.Hooks() {
            @Override
            public void refreshPlayers(Collection<UUID> players) {
                if (colors != null) colors.refreshLater(players, 0);
            }

            @Override
            public void markDirty() {
                dirty.set(true);
            }
        });
        storage = new TeamStorage(getDataFolder(), getLogger());
        storage.load(teams);

        InviteManager invites = new InviteManager(TimeUnit.SECONDS.toMillis(Math.max(10, config.getInt("invites.expire-seconds", 60))));
        TeamActions actions = new TeamActions(teams, invites);
        TeamMenus menus = new TeamMenus(this, actions);

        colors = new TeamColorService(this, teams);
        colors.register();

        TeamCommand teamCommand = new TeamCommand(actions, menus);
        PluginCommand team = getCommand("team");
        if (team != null) {
            team.setExecutor(teamCommand);
            team.setTabCompleter(teamCommand);
        }
        PluginCommand tc = getCommand("tc");
        if (tc != null) tc.setExecutor(new TeamChatCommand(actions));
        getServer().getPluginManager().registerEvents(new PlayerListener(actions, colors), this);

        getServer().getAsyncScheduler().runAtFixedRate(this, task -> saveIfDirty(), 5, 5, TimeUnit.SECONDS);
        getServer().getAsyncScheduler().runAtFixedRate(this, task -> invites.purgeExpired(), 30, 30, TimeUnit.SECONDS);
        getServer().getAsyncScheduler().runAtFixedRate(this, task -> actions.expireTeams(), 0, 30, TimeUnit.SECONDS);

        List<UUID> online = Bukkit.getOnlinePlayers().stream().map(Player::getUniqueId).toList();
        colors.refreshLater(online, 1000);
    }

    @Override
    public void onDisable() {
        getServer().getAsyncScheduler().cancelTasks(this);
        if (teams != null && storage != null) {
            dirty.set(false);
            storage.write(storage.snapshot(teams));
        }
        if (colors != null) colors.shutdown();
    }

    private void saveIfDirty() {
        if (dirty.compareAndSet(true, false)) storage.write(storage.snapshot(teams));
    }
}
