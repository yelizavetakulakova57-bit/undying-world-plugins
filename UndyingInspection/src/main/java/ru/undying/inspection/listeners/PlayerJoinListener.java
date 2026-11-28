package ru.undying.inspection.listeners;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import ru.undying.inspection.UndyingInspection;
import ru.undying.inspection.utils.ChatUtil;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.concurrent.CompletableFuture;

public class PlayerJoinListener implements Listener {

    private final UndyingInspection plugin;

    public PlayerJoinListener() {
        this.plugin = UndyingInspection.getInstance();
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();

        // Добавление в BossBar
        plugin.getBossBarManager().addPlayer(player);

        // Проверка наград
        CompletableFuture.runAsync(() -> {
            boolean hasRewards = false;
            String sql = "SELECT 1 FROM inspection_rewards WHERE uuid = ? AND claimed = 0 LIMIT 1";

            try (Connection conn = java.sql.DriverManager.getConnection("jdbc:sqlite:" + plugin.getDataFolder() + "/database.db");
                 PreparedStatement pstmt = conn.prepareStatement(sql)) {

                pstmt.setString(1, player.getUniqueId().toString());
                try (ResultSet rs = pstmt.executeQuery()) {
                    if (rs.next()) {
                        hasRewards = true;
                    }
                }
            } catch (SQLException e) {
                plugin.getLogger().severe("Error checking rewards for " + player.getName() + ": " + e.getMessage());
            }

            if (hasRewards) {
                Bukkit.getScheduler().runTaskLater(plugin, () -> {
                    if (player.isOnline()) {
                        String msg = plugin.getConfig().getString("messages.rewards.notify_on_join", "");
                        player.sendMessage(ChatUtil.format(msg));
                    }
                }, 100L);
            }
        });
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        plugin.getBossBarManager().removePlayer(event.getPlayer());
    }
}