package ru.undyingparticles.config;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import ru.undyingparticles.UndyingParticles;
import ru.undyingparticles.model.ParticleShape;

import java.io.File;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

public class ConfigManager {

    private final UndyingParticles plugin;

    private FileConfiguration config;
    private FileConfiguration messages;
    private FileConfiguration data;

    private File configFile;
    private File messagesFile;
    private File dataFile;

    // Кэш для хранения количества частиц: Map<ParticleId, Map<ShapeType, Amount>>
    private final Map<String, Map<ParticleShape, Integer>> particleShapesAmount = new HashMap<>();

    public ConfigManager(UndyingParticles plugin) {
        this.plugin = plugin;
    }

    public void loadConfigs() {
        if (!plugin.getDataFolder().exists()) {
            plugin.getDataFolder().mkdir();
        }

        configFile = new File(plugin.getDataFolder(), "config.yml");
        if (!configFile.exists()) {
            plugin.saveResource("config.yml", false);
        }
        config = YamlConfiguration.loadConfiguration(configFile);

        messagesFile = new File(plugin.getDataFolder(), "messages.yml");
        if (!messagesFile.exists()) {
            plugin.saveResource("messages.yml", false);
        }
        messages = YamlConfiguration.loadConfiguration(messagesFile);

        dataFile = new File(plugin.getDataFolder(), "data.yml");
        if (!dataFile.exists()) {
            try {
                dataFile.createNewFile();
            } catch (IOException e) {
                plugin.getLogger().severe("Не удалось создать data.yml!");
                e.printStackTrace();
            }
        }
        data = YamlConfiguration.loadConfiguration(dataFile);

        loadShapesAmounts();
    }

    public void saveData() {
        try {
            data.save(dataFile);
        } catch (IOException e) {
            plugin.getLogger().severe("Ошибка при сохранении data.yml!");
            e.printStackTrace();
        }
    }

    public void reloadConfigs() {
        config = YamlConfiguration.loadConfiguration(configFile);
        messages = YamlConfiguration.loadConfiguration(messagesFile);
        data = YamlConfiguration.loadConfiguration(dataFile);

        loadShapesAmounts();
    }

    private void loadShapesAmounts() {
        particleShapesAmount.clear();
        ConfigurationSection sec = config.getConfigurationSection("particles");
        if (sec != null) {
            for (String key : sec.getKeys(false)) {
                Map<ParticleShape, Integer> amounts = new HashMap<>();
                ConfigurationSection amountSec = sec.getConfigurationSection(key + ".shapes_amount");

                if (amountSec != null) {
                    for (ParticleShape shape : ParticleShape.values()) {
                        if (amountSec.contains(shape.name())) {
                            amounts.put(shape, amountSec.getInt(shape.name()));
                        }
                    }
                }
                particleShapesAmount.put(key, amounts);
            }
        }
    }

    public int getShapeAmount(String particleId, ParticleShape shape) {
        Map<ParticleShape, Integer> amounts = particleShapesAmount.get(particleId);
        if (amounts != null && amounts.containsKey(shape)) {
            return amounts.get(shape);
        }
        return 5; // Fallback-значение по умолчанию
    }

    public FileConfiguration getConfig() {
        return config;
    }

    public FileConfiguration getMessages() {
        return messages;
    }

    public FileConfiguration getData() {
        return data;
    }
}