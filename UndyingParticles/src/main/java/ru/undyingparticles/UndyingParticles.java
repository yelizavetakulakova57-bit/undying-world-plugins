package ru.undyingparticles;

import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;
import ru.undyingparticles.command.ParticleCommand;
import ru.undyingparticles.config.ConfigManager;
import ru.undyingparticles.listener.GuiListener;
import ru.undyingparticles.listener.PlayerListener;
import ru.undyingparticles.model.DataManager;
import ru.undyingparticles.task.ParticleTask;

public final class UndyingParticles extends JavaPlugin {

    private static UndyingParticles instance;
    private ConfigManager configManager;
    private DataManager dataManager;
    private BukkitTask particleTask;

    @Override
    public void onEnable() {
        instance = this;

        this.configManager = new ConfigManager(this);
        this.configManager.loadConfigs();
        this.dataManager = new DataManager(this);

        getServer().getPluginManager().registerEvents(new PlayerListener(this), this);
        getServer().getPluginManager().registerEvents(new GuiListener(this), this);

        ParticleCommand command = new ParticleCommand(this);
        getCommand("particles").setExecutor(command);
        getCommand("particles").setTabCompleter(command);

        startTask();

        getLogger().info("UndyingParticles успешно запущен!");
    }

    public void startTask() {
        if (particleTask != null && !particleTask.isCancelled()) {
            particleTask.cancel();
        }
        long interval = getConfigManager().getConfig().getLong("settings.update-interval", 5L);
        particleTask = new ParticleTask(this).runTaskTimer(this, 0L, interval);
    }

    @Override
    public void onDisable() {
        if (this.dataManager != null) {
            this.dataManager.saveAll();
        }
        getLogger().info("UndyingParticles выключен!");
    }

    public static UndyingParticles getInstance() {
        return instance;
    }

    public ConfigManager getConfigManager() {
        return configManager;
    }

    public DataManager getDataManager() {
        return dataManager;
    }
}