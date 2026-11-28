package com.undyingworld.undyingfeatures.modules;

import com.undyingworld.undyingfeatures.UndyingFeatures;
import org.bukkit.event.HandlerList;

import java.util.ArrayList;
import java.util.List;

public class ModuleManager {

    private final UndyingFeatures plugin;
    private final List<FeatureModule> activeModules = new ArrayList<>();

    public ModuleManager(UndyingFeatures plugin) {
        this.plugin = plugin;
    }

    public void loadModules() {
        registerModule(new SpitModule(plugin));
        registerModule(new ScaleModule(plugin));
        registerModule(new TorchModule(plugin));
        registerModule(new RadiusModule(plugin));
        registerModule(new NickModule(plugin));
        registerModule(new ChunkloadModule(plugin));
        registerModule(new ArchitectModule(plugin)); // Заменен DebugStick на Architect
        registerModule(new ItemNameModule(plugin));
        registerModule(new ItemLoreModule(plugin));
        registerModule(new ScoreboardModule(plugin));

        if (plugin.getCommand("undyingfeatures") != null) {
            plugin.getCommand("undyingfeatures").setExecutor(new AdminCommand(plugin));
        }

        for (FeatureModule module : activeModules) {
            try {
                module.onEnable();
                plugin.getLogger().info("Модуль загружен: " + module.getModuleName());
            } catch (Exception e) {
                plugin.getLogger().severe("Ошибка при загрузке модуля " + module.getModuleName() + ": " + e.getMessage());
            }
        }
    }

    public void unloadModules() {
        for (FeatureModule module : activeModules) {
            try {
                module.onDisable();
                plugin.getLogger().info("Модуль выключен: " + module.getModuleName());
            } catch (Exception e) {
                plugin.getLogger().severe("Ошибка при выключении модуля " + module.getModuleName() + ": " + e.getMessage());
            }
        }
        activeModules.clear();
        HandlerList.unregisterAll(plugin);
    }

    public void reloadAll() {
        unloadModules();
        plugin.getConfigManager().reloadAll();
        loadModules();
    }

    private void registerModule(FeatureModule module) {
        activeModules.add(module);
    }
}