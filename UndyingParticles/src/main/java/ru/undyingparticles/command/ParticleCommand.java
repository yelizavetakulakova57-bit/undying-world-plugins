package ru.undyingparticles.command;

import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import ru.undyingparticles.UndyingParticles;
import ru.undyingparticles.gui.ParticleGUI;
import ru.undyingparticles.model.ParticleShape;
import ru.undyingparticles.model.PlayerParticleData;

import java.util.ArrayList;
import java.util.List;

public class ParticleCommand implements CommandExecutor, TabCompleter {

    private final UndyingParticles plugin;
    private final MiniMessage mm = MiniMessage.miniMessage();

    public ParticleCommand(UndyingParticles plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String[] args) {
        String prefix = plugin.getConfigManager().getMessages().getString("prefix", "");

        // 1. Команда перезагрузки доступна как игрокам, так и консоли сервера
        if (args.length > 0 && args[0].equalsIgnoreCase("reload")) {
            if (sender instanceof Player && !sender.hasPermission("undyingparticles.admin")) {
                sender.sendMessage(mm.deserialize(prefix + plugin.getConfigManager().getMessages().getString("no-permission", "<red>У вас нет прав на это действие.")));
                return true;
            }
            plugin.getConfigManager().reloadConfigs();
            plugin.startTask(); // Применяем изменения интервала таска на лету
            sender.sendMessage(mm.deserialize(prefix + plugin.getConfigManager().getMessages().getString("reloaded", "<green>Конфигурации плагина успешно перезагружены!")));
            return true;
        }

        // 2. Блокируем доступ консоли к остальным (игровым) командам
        if (!(sender instanceof Player)) {
            sender.sendMessage("Только игроки могут открывать это меню. Для перезагрузки введите: /particles reload");
            return true;
        }

        Player player = (Player) sender;

        if (args.length == 0) {
            new ParticleGUI(plugin, player).open();
            return true;
        }

        if (args[0].equalsIgnoreCase("off")) {
            PlayerParticleData data = plugin.getDataManager().getPlayerData(player.getUniqueId());
            if (data != null) {
                data.setActiveParticleId(null);
                player.sendMessage(mm.deserialize(prefix + plugin.getConfigManager().getMessages().getString("plugin-off", "<yellow>Отображение частиц выключено.")));
            }
            return true;
        }

        if (args[0].equalsIgnoreCase("type")) {
            if (args.length < 2) {
                player.sendMessage(mm.deserialize(prefix + "<red>Укажите форму: trail, halo, wings, spiral"));
                return true;
            }

            String shapeName = args[1].toUpperCase();
            ParticleShape shape;
            try {
                shape = ParticleShape.valueOf(shapeName);
            } catch (IllegalArgumentException e) {
                player.sendMessage(mm.deserialize(prefix + "<red>Неизвестная форма. Доступно: trail, halo, wings, spiral"));
                return true;
            }

            if (!player.hasPermission(shape.getPermission()) && !player.hasPermission("undyingparticles.shape.*")) {
                player.sendMessage(mm.deserialize(prefix + plugin.getConfigManager().getMessages().getString("no-permission", "<red>У вас нет прав на это действие.")));
                return true;
            }

            PlayerParticleData data = plugin.getDataManager().getPlayerData(player.getUniqueId());
            if (data != null) {
                data.setActiveShape(shape);
                String msg = plugin.getConfigManager().getMessages().getString("shape-selected", "<green>Вы сменили форму частиц на: <name>");
                player.sendMessage(mm.deserialize(prefix + msg.replace("<name>", shape.getDisplayName())));
            }
            return true;
        }

        player.sendMessage(mm.deserialize(prefix + "<red>Неизвестная подкоманда. Используйте /particles"));
        return true;
    }

    @Override
    public @Nullable List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command, @NotNull String alias, @NotNull String[] args) {
        List<String> completions = new ArrayList<>();

        if (args.length == 1) {
            completions.add("reload");
            completions.add("off");
            completions.add("type");
        } else if (args.length == 2 && args[0].equalsIgnoreCase("type")) {
            for (ParticleShape shape : ParticleShape.values()) {
                completions.add(shape.name().toLowerCase());
            }
        }

        List<String> result = new ArrayList<>();
        for (String c : completions) {
            if (c.toLowerCase().startsWith(args[args.length - 1].toLowerCase())) {
                result.add(c);
            }
        }
        return result;
    }
}