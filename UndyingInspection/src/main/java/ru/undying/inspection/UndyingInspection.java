package ru.undying.inspection;

import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;
import ru.undying.inspection.commands.InspectionCommand;
import ru.undying.inspection.config.GUIConfig;
import ru.undying.inspection.database.DatabaseManager;
import ru.undying.inspection.gui.GUIListener;
import ru.undying.inspection.listeners.ChatRejectListener;
import ru.undying.inspection.listeners.PlayerJoinListener;
import ru.undying.inspection.utils.BossBarManager;
import ru.undying.inspection.utils.ChatUtil;

import java.io.File;

public final class UndyingInspection extends JavaPlugin {

    private static UndyingInspection instance;
    private DatabaseManager databaseManager;
    private GUIConfig guiConfig;
    private BossBarManager bossBarManager;
    private FileConfiguration messagesConfig;

    @Override
    public void onEnable() {
        instance = this;

        saveDefaultConfig();
        reloadMessagesConfig(); // Загружаем messages.yml

        guiConfig = new GUIConfig(this);
        databaseManager = new DatabaseManager(this);
        bossBarManager = new BossBarManager(this);

        getServer().getPluginManager().registerEvents(new GUIListener(), this);
        getServer().getPluginManager().registerEvents(new ChatRejectListener(), this);
        getServer().getPluginManager().registerEvents(new PlayerJoinListener(), this);

        InspectionCommand cmd = new InspectionCommand();
        getCommand("inspection").setExecutor(cmd);
        getCommand("inspection").setTabCompleter(cmd);

        getServer().getConsoleSender().sendMessage(ChatUtil.format("<green>UndyingInspection v1.0 успешно запущен!</green>"));
    }

    @Override
    public void onDisable() {
        if (bossBarManager != null) {
            bossBarManager.stopSession();
        }
        getServer().getConsoleSender().sendMessage(ChatUtil.format("<red>UndyingInspection выключен.</red>"));
    }

    public void reloadMessagesConfig() {
        File msgFile = new File(getDataFolder(), "messages.yml");
        if (!msgFile.exists()) {
            saveResource("messages.yml", false);
        }
        messagesConfig = YamlConfiguration.loadConfiguration(msgFile);
    }

    public FileConfiguration getMessagesConfig() {
        return messagesConfig;
    }

    public static UndyingInspection getInstance() {
        return instance;
    }

    public DatabaseManager getDatabaseManager() {
        return databaseManager;
    }

    public GUIConfig getGuiConfig() {
        return guiConfig;
    }

    public BossBarManager getBossBarManager() {
        return bossBarManager;
    }
}