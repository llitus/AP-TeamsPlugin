package net.anarchyphase.plugin;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.lang.reflect.Method;
import java.util.UUID;

public final class Bedrock {

    private static volatile boolean resolved;
    private static Object api;
    private static Method isFloodgatePlayer;

    private Bedrock() {
    }

    public static boolean is(Player player) {
        UUID id = player.getUniqueId();
        resolve();
        if (api != null) {
            try {
                return (boolean) isFloodgatePlayer.invoke(api, id);
            } catch (ReflectiveOperationException | RuntimeException ignored) {
            }
        }
        return id.getMostSignificantBits() == 0L;
    }

    private static void resolve() {
        if (resolved) return;
        synchronized (Bedrock.class) {
            if (resolved) return;
            if (Bukkit.getPluginManager().getPlugin("floodgate") != null) {
                try {
                    Class<?> type = Class.forName("org.geysermc.floodgate.api.FloodgateApi");
                    api = type.getMethod("getInstance").invoke(null);
                    isFloodgatePlayer = type.getMethod("isFloodgatePlayer", UUID.class);
                } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
                    api = null;
                }
            }
            resolved = true;
        }
    }
}
