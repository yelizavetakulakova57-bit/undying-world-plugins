package ru.undying.inspection.listeners;

import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import ru.undying.inspection.UndyingInspection;
import ru.undying.inspection.utils.ChatUtil;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class ChatRejectListener implements Listener {

    private static final Map<UUID, UUID> pendingRejections = new ConcurrentHashMap<>();

    public static void addPendingRejection(Player moderator, UUID targetPlayerUuid) {
        pendingRejections.put(moderator.getUniqueId(), targetPlayerUuid);
    }

    // 1. Перехват современного события Paper (наивысший приоритет)
    @EventHandler(priority = EventPriority.LOWEST)
    public void onPaperChat(AsyncChatEvent event) {
        Player moderator = event.getPlayer();
        if (!pendingRejections.containsKey(moderator.getUniqueId())) return;

        event.setCancelled(true);
        String reason = PlainTextComponentSerializer.plainText().serialize(event.message());
        processRejection(moderator, reason);
    }

    // 2. Перехват классического события (для старых плагинов на чат типа EssentialsChat)
    @EventHandler(priority = EventPriority.LOWEST)
    public void onLegacyChat(AsyncPlayerChatEvent event) {
        Player moderator = event.getPlayer();
        if (!pendingRejections.containsKey(moderator.getUniqueId())) return;

        event.setCancelled(true);
        event.getRecipients().clear(); // Жестко удаляем всех получателей
        String reason = event.getMessage();
        processRejection(moderator, reason);
    }

    private synchronized void processRejection(Player moderator, String reason) {
        // Извлекаем и сразу удаляем из мапы, чтобы событие не сработало дважды
        UUID targetPlayerUuid = pendingRejections.remove(moderator.getUniqueId());
        if (targetPlayerUuid == null) return;

        UndyingInspection plugin = UndyingInspection.getInstance();
        String prefix = plugin.getMessagesConfig().getString("prefix", "");

        if (reason.equalsIgnoreCase("cancel")) {
            moderator.sendMessage(ChatUtil.format(prefix + "<yellow>Отклонение заявки отменено.</yellow>"));
            return;
        }

        plugin.getDatabaseManager().updateRequestStatus(targetPlayerUuid, "REJECTED", reason).thenRun(() -> {
            String modMsg = plugin.getMessagesConfig().getString("mod.rejected", "<red>Заявка отклонена.</red>")
                    .replace("{player}", Bukkit.getOfflinePlayer(targetPlayerUuid).getName());
            moderator.sendMessage(ChatUtil.format(prefix + modMsg));

            Player targetPlayer = Bukkit.getPlayer(targetPlayerUuid);
            if (targetPlayer != null) {
                String rejectMsg = plugin.getMessagesConfig().getString("mod.notify_player_rejected", "")
                        .replace("{reason}", reason);
                targetPlayer.sendMessage(ChatUtil.format(prefix + rejectMsg));
            }
        });
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        pendingRejections.remove(event.getPlayer().getUniqueId());
    }
}