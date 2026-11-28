package com.undyingworld.undyingfeatures.config;

import com.undyingworld.undyingfeatures.UndyingFeatures;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public class ConfigManager {

    private final UndyingFeatures plugin;
    // Используем ConcurrentHashMap для безопасного доступа при асинхронном reload
    private final Map<String, FileConfiguration> configs = new ConcurrentHashMap<>();
    private final Map<String, File> configFiles = new ConcurrentHashMap<>();

    public ConfigManager(UndyingFeatures plugin) {
        this.plugin = plugin;
    }

    public void loadAll() {
        createAndLoad("config.yml");
        createAndLoad("messages.yml");
        createAndLoad("menus.yml");
    }

    private void createAndLoad(String fileName) {
        File file = new File(plugin.getDataFolder(), fileName);
        if (!file.exists()) {
            file.getParentFile().mkdirs();
            plugin.saveResource(fileName, false);
        }

        FileConfiguration config = YamlConfiguration.loadConfiguration(file);

        try (InputStream stream = plugin.getResource(fileName)) {
            if (stream != null) {
                config.setDefaults(YamlConfiguration.loadConfiguration(
                        new InputStreamReader(stream, StandardCharsets.UTF_8)));
            }
        } catch (Exception e) {
            plugin.getLogger().severe("Не удалось прочитать встроенный ресурс " + fileName + ": " + e.getMessage());
        }

        configs.put(fileName, config);
        configFiles.put(fileName, file);
    }

    public FileConfiguration getConfig(String fileName) {
        FileConfiguration config = configs.get(fileName);
        if (config == null) {
            throw new IllegalArgumentException("Конфигурация '" + fileName + "' не загружена.");
        }
        return config;
    }

    public void saveConfig(String fileName) {
        FileConfiguration config = configs.get(fileName);
        File file = configFiles.get(fileName);
        if (config == null || file == null) {
            throw new IllegalArgumentException("Файл конфигурации '" + fileName + "' не найден для сохранения.");
        }
        try {
            config.save(file);
        } catch (IOException e) {
            plugin.getLogger().severe("Не удалось сохранить файл " + fileName + ": " + e.getMessage());
        }
    }

    public void reloadAll() {
        loadAll();
    }
}