package ru.undyingparticles.model;

import org.bukkit.configuration.file.FileConfiguration;
import ru.undyingparticles.UndyingParticles;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public class DataManager {

    private final UndyingParticles plugin;
    private final Map<UUID, PlayerParticleData> cache = new HashMap<>();

    public DataManager(UndyingParticles plugin) {
        this.plugin = plugin;
    }

    // Получить данные игрока из кэша
    public PlayerParticleData getPlayerData(UUID uuid) {
        return cache.get(uuid);
    }

    // Загрузка данных из data.yml в оперативную память (вызывается при входе)
    public void loadPlayer(UUID uuid) {
        FileConfiguration data = plugin.getConfigManager().getData();
        String path = "players." + uuid.toString();

        String particleId = data.getString(path + ".particle", null);
        String shapeStr = data.getString(path + ".shape", null);

        // null означает, что игрок никогда явно не выбирал форму (не путать с реальным выбором TRAIL)
        ParticleShape shape = null;
        if (shapeStr != null) {
            try {
                shape = ParticleShape.valueOf(shapeStr.toUpperCase());
            } catch (IllegalArgumentException e) {
                shape = null;
            }
        }

        PlayerParticleData playerData = new PlayerParticleData(uuid, particleId, shape);
        cache.put(uuid, playerData);
    }

    // Сохранение данных из памяти в структуру конфига
    public void savePlayer(UUID uuid) {
        PlayerParticleData playerData = cache.get(uuid);
        if (playerData == null) return;

        FileConfiguration data = plugin.getConfigManager().getData();
        String path = "players." + uuid.toString();

        data.set(path + ".particle", playerData.getActiveParticleId());
        data.set(path + ".shape", playerData.getActiveShape() != null ? playerData.getActiveShape().name() : null);
    }

    // Выгрузка игрока из памяти (вызывается при выходе)
    public void removePlayer(UUID uuid) {
        savePlayer(uuid);
        cache.remove(uuid);
    }

    // Сохранение всех данных (вызывается при выключении сервера)
    public void saveAll() {
        for (UUID uuid : cache.keySet()) {
            savePlayer(uuid);
        }
        plugin.getConfigManager().saveData();
    }
}