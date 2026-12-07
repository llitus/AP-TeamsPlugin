package net.anarchyphase.plugin.team;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.Logger;

public final class TeamStorage {

    private final File file;
    private final Logger logger;

    public TeamStorage(File dataFolder, Logger logger) {
        this.file = new File(dataFolder, "teams.yml");
        this.logger = logger;
    }

    public void load(TeamManager manager) {
        if (!file.exists()) return;
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        List<Team> teams = new ArrayList<>();
        ConfigurationSection teamsSection = yaml.getConfigurationSection("teams");
        if (teamsSection != null) {
            for (String key : teamsSection.getKeys(false)) {
                ConfigurationSection s = teamsSection.getConfigurationSection(key);
                if (s == null) continue;
                try {
                    TeamColor color = TeamColor.fromId(s.getString("color"));
                    List<UUID> members = s.getStringList("members").stream().map(UUID::fromString).toList();
                    teams.add(TeamManager.restore(UUID.fromString(key),
                            color == null ? TeamColor.WHITE : color,
                            UUID.fromString(s.getString("owner", "")), s.getLong("created-at"), members));
                } catch (IllegalArgumentException e) {
                    logger.warning("Skipping broken team entry " + key + " in teams.yml: " + e.getMessage());
                }
            }
        }
        Map<UUID, List<UUID>> lastTeams = new HashMap<>();
        ConfigurationSection lastSection = yaml.getConfigurationSection("last-team");
        if (lastSection != null) {
            for (String key : lastSection.getKeys(false)) {
                try {
                    lastTeams.put(UUID.fromString(key),
                            lastSection.getStringList(key).stream().map(UUID::fromString).toList());
                } catch (IllegalArgumentException ignored) {
                }
            }
        }
        manager.load(teams, lastTeams);
        logger.info("Loaded " + teams.size() + " teams.");
    }

    public String snapshot(TeamManager manager) {
        YamlConfiguration yaml = new YamlConfiguration();
        for (Team team : manager.teams()) {
            String path = "teams." + team.id();
            yaml.set(path + ".color", team.color().id());
            yaml.set(path + ".owner", team.owner().toString());
            yaml.set(path + ".created-at", team.createdAt());
            yaml.set(path + ".members", team.members().stream().map(UUID::toString).toList());
        }
        manager.lastTeamSnapshot().forEach((player, members) ->
                yaml.set("last-team." + player, members.stream().map(UUID::toString).toList()));
        return yaml.saveToString();
    }

    public synchronized void write(String content) {
        try {
            Files.createDirectories(file.getParentFile().toPath());
            File tmp = new File(file.getParentFile(), "teams.yml.tmp");
            Files.writeString(tmp.toPath(), content);
            Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            logger.log(Level.SEVERE, "Could not save teams.yml", e);
        }
    }
}
