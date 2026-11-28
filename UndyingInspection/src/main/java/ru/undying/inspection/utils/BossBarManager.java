package ru.undying.inspection.utils;

import net.kyori.adventure.bossbar.BossBar;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import ru.undying.inspection.UndyingInspection;
import ru.undying.inspection.models.InspectionRequest;

import java.util.List;

public class BossBarManager {
    private final UndyingInspection plugin;
    private BossBar activeBossBar;
    private boolean isSessionActive = false;

    public BossBarManager(UndyingInspection plugin) {
        this.plugin = plugin;
    }

    public boolean isSessionActive() {
        return isSessionActive;
    }

    public void startSession() {
        if (!plugin.getConfig().getBoolean("bossbar.enabled", true)) return;

        if (activeBossBar != null) {
            for (Player p : Bukkit.getOnlinePlayers()) {
                p.hideBossBar(activeBossBar);
            }
        }

        String colorStr = plugin.getConfig().getString("bossbar.color", "YELLOW").toUpperCase();
        String styleStr = plugin.getConfig().getString("bossbar.style", "SEGMENTED_10").toUpperCase();

        BossBar.Color color;
        BossBar.Overlay overlay;

        try {
            color = BossBar.Color.valueOf(colorStr);
        } catch (Exception e) {
            color = BossBar.Color.YELLOW;
        }

        switch (styleStr) {
            case "SEGMENTED_6" -> overlay = BossBar.Overlay.NOTCHED_6;
            case "SEGMENTED_10" -> overlay = BossBar.Overlay.NOTCHED_10;
            case "SEGMENTED_12" -> overlay = BossBar.Overlay.NOTCHED_12;
            case "SEGMENTED_20" -> overlay = BossBar.Overlay.NOTCHED_20;
            default -> overlay = BossBar.Overlay.PROGRESS;
        }

        activeBossBar = BossBar.bossBar(ChatUtil.format("Загрузка..."), 0.0f, color, overlay);
        isSessionActive = true;

        for (Player p : Bukkit.getOnlinePlayers()) {
            p.showBossBar(activeBossBar);
        }

        updateProgress();
    }

    public void updateProgress() {
        if (!isSessionActive || activeBossBar == null) return;

        plugin.getDatabaseManager().getAllRequests().thenAccept(requests -> {
            List<InspectionRequest> validRequests = requests.stream()
                    .filter(r -> r.getStatus().equalsIgnoreCase("APPROVED") || r.getStatus().equalsIgnoreCase("VISITED"))
                    .toList();

            long visitedCount = validRequests.stream().filter(r -> r.getStatus().equalsIgnoreCase("VISITED")).count();
            int total = validRequests.size();

            float progress = total == 0 ? 0f : (float) visitedCount / total;

            String rawTitle = plugin.getConfig().getString("bossbar.title", "Прогресс: {visited}/{total}");

            String finalTitle = rawTitle.replace("{visited}", String.valueOf(visitedCount))
                    .replace("{total}", String.valueOf(total));

            Bukkit.getScheduler().runTask(plugin, () -> {
                activeBossBar.name(ChatUtil.format(finalTitle));
                activeBossBar.progress(Math.min(1.0f, Math.max(0.0f, progress)));
            });
        });
    }

    public void stopSession() {
        isSessionActive = false;
        if (activeBossBar != null) {
            for (Player p : Bukkit.getOnlinePlayers()) {
                p.hideBossBar(activeBossBar);
            }
            activeBossBar = null;
        }
    }

    public void addPlayer(Player player) {
        if (isSessionActive && activeBossBar != null) {
            player.showBossBar(activeBossBar);
        }
    }

    public void removePlayer(Player player) {
        if (activeBossBar != null) {
            player.hideBossBar(activeBossBar);
        }
    }
}