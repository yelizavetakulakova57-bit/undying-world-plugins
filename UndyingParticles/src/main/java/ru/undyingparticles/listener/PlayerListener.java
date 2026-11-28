package ru.undyingparticles.listener;

import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import ru.undyingparticles.UndyingParticles;
import ru.undyingparticles.model.ParticleShape;
import ru.undyingparticles.model.PlayerParticleData;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public class PlayerListener implements Listener {

    // Задержка перед отправкой сообщений об истечении прав, чтобы они не терялись
    // среди остальных сообщений при входе (приветствие, объявление о входе, ...) и оставались заметны игроку
    private static final long EXPIRATION_MESSAGE_DELAY_TICKS = 40L;

    private final UndyingParticles plugin;

    public PlayerListener(UndyingParticles plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onPlayerJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        UUID uuid = player.getUniqueId();

        // 1. Загружаем данные игрока в кэш из data.yml
        plugin.getDataManager().loadPlayer(uuid);
        PlayerParticleData data = plugin.getDataManager().getPlayerData(uuid);

        if (data == null) return;

        boolean dataChanged = false;
        List<String> expirationMessages = new ArrayList<>();
        String prefix = plugin.getConfigManager().getMessages().getString("prefix", "<gray>[<gradient:gold:yellow>Частицы</gradient>]</gray> ");

        // 2. Проверка истечения прав на конкретную частицу
        // (activeParticleId == null значит частица никогда не выбиралась — сбрасывать и сообщать нечего)
        String activeParticle = data.getActiveParticleId();
        if (activeParticle != null) {
            String permission = plugin.getConfigManager().getConfig().getString("particles." + activeParticle + ".permission");

            // Если пермишн указан в конфиге, и у игрока нет ни его, ни общего права (*)
            if (permission != null && !player.hasPermission(permission) && !player.hasPermission("undyingparticles.effect.*")) {
                data.setActiveParticleId(null); // Выключаем частицу
                dataChanged = true;
                expirationMessages.add(prefix + "<red>Срок действия ваших прав на частицы истек. Эффект отключен.");
            }
        }

        // 3. Проверка истечения прав на форму (анимацию)
        // (activeShape == null значит форма никогда не выбиралась явно — это не потеря прав, а просто новый игрок,
        // поэтому сбрасывать её и слать сообщение не нужно)
        ParticleShape activeShape = data.getActiveShape();
        if (activeShape != null && !player.hasPermission(activeShape.getPermission()) && !player.hasPermission("undyingparticles.shape.*")) {
            data.setActiveShape(null); // Сбрасываем — дефолтная форма подставится при отображении/рендере
            dataChanged = true;

            // Если не было сообщения об отключении частицы, отправляем это
            if (expirationMessages.isEmpty()) {
                expirationMessages.add(prefix + "<red>Срок действия ваших прав на форму частиц истек. Форма сброшена.");
            }
        }

        // 4. Если права обнулились, сразу принудительно сохраняем изменения на диск
        if (dataChanged) {
            plugin.getDataManager().savePlayer(uuid);
            plugin.getConfigManager().saveData();
        }

        // 5. Сообщения об истечении отправляем с задержкой, чтобы они не оказались в самом верху чата
        // и не потерялись среди последующих join-сообщений других плагинов
        if (!expirationMessages.isEmpty()) {
            MiniMessage mm = MiniMessage.miniMessage();
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (!player.isOnline()) return;
                for (String message : expirationMessages) {
                    player.sendMessage(mm.deserialize(message));
                }
            }, EXPIRATION_MESSAGE_DELAY_TICKS);
        }
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        // Сохраняем данные в data.yml и удаляем из оперативной памяти
        plugin.getDataManager().removePlayer(event.getPlayer().getUniqueId());
    }
}