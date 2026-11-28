package com.undyingworld.undyingfeatures.modules;

import com.undyingworld.undyingfeatures.UndyingFeatures;
import com.undyingworld.undyingfeatures.utils.MessageUtil;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.jetbrains.annotations.NotNull;

public class AdminCommand implements CommandExecutor {

    private final UndyingFeatures plugin;

    public AdminCommand(UndyingFeatures plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, String[] args) {
        if (!sender.hasPermission("undyingfeatures.admin")) {
            sender.sendMessage(MessageUtil.parse("general.no_permission"));
            return true;
        }

        if (args.length != 1 || !args[0].equalsIgnoreCase("reload")) {
            sender.sendMessage(Component.text("Использование: /" + label + " reload", NamedTextColor.RED));
            return true;
        }

        long start = System.currentTimeMillis();

        // Чтение файлов конфигурации с диска не требует главного потока, поэтому уходит в async.
        plugin.getServer().getAsyncScheduler().runNow(plugin, task -> {
            try {
                plugin.getConfigManager().reloadAll();
            } catch (Exception e) {
                plugin.getLogger().severe("Критическая ошибка при перезагрузке конфигурации: " + e.getMessage());
                plugin.getServer().getGlobalRegionScheduler().execute(plugin, () -> {
                    sender.sendMessage(Component.text("[Фичи] Ошибка перезагрузки: " + e.getMessage(), NamedTextColor.RED));
                });
                return;
            }

            // А вот пере-регистрация модулей (ивенты, команды, PlaceholderAPI-экспаншены)
            // обязана выполняться синхронно на главном потоке — иначе Bukkit/PAPI кидают ошибку.
            plugin.getServer().getGlobalRegionScheduler().execute(plugin, () -> {
                try {
                    plugin.getModuleManager().reloadAll();

                    if (NickModule.getInstance() != null) {
                        NickModule.getInstance().loadMenuCache();
                    }

                    long elapsed = System.currentTimeMillis() - start;
                    sender.sendMessage(Component.text("[Фичи] Перезагрузка завершена за " + elapsed + " мс.", NamedTextColor.GREEN));
                    sender.sendMessage(MessageUtil.parse("general.reload_success"));
                } catch (Exception e) {
                    plugin.getLogger().severe("Критическая ошибка при перезагрузке: " + e.getMessage());
                    sender.sendMessage(Component.text("[Фичи] Ошибка перезагрузки: " + e.getMessage(), NamedTextColor.RED));
                }
            });
        });

        return true;
    }
}