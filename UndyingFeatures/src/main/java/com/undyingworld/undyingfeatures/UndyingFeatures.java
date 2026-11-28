package com.undyingworld.undyingfeatures;

import com.undyingworld.undyingfeatures.config.ConfigManager;
import com.undyingworld.undyingfeatures.database.DatabaseManager;
import com.undyingworld.undyingfeatures.modules.AdminCommand;
import com.undyingworld.undyingfeatures.modules.ModuleManager;
import org.bukkit.command.PluginCommand;
import org.bukkit.plugin.java.JavaPlugin;

public final class UndyingFeatures extends JavaPlugin {

    private static UndyingFeatures instance;
    private ConfigManager configManager;
    private DatabaseManager databaseManager;
    private ModuleManager moduleManager;

    @Override
    public void onEnable() {
        instance = this;

        this.configManager = new ConfigManager(this);
        this.configManager.loadAll();

        this.databaseManager = new DatabaseManager(this);
        this.databaseManager.connect();

        this.moduleManager = new ModuleManager(this);
        this.moduleManager.loadModules();

        PluginCommand adminCmd = getCommand("undyingfeatures");
        if (adminCmd != null) {
            adminCmd.setExecutor(new AdminCommand(this));
        }

        getLogger().info("UndyingFeatures успешно запущен на Paper/Folia API.");
    }

    @Override
    public void onDisable() {
        if (this.moduleManager != null) {
            this.moduleManager.unloadModules();
        }
        if (this.databaseManager != null) {
            this.databaseManager.disconnect();
        }
        getServer().getAsyncScheduler().cancelTasks(this);
        getServer().getGlobalRegionScheduler().cancelTasks(this);
        getLogger().info("UndyingFeatures выключен, пулы БД закрыты, кэш очищен.");
    }

    public static UndyingFeatures getInstance() {
        return instance;
    }

    public ConfigManager getConfigManager() {
        return configManager;
    }

    public DatabaseManager getDatabaseManager() {
        return databaseManager;
    }

    public ModuleManager getModuleManager() {
        return moduleManager;
    }
}