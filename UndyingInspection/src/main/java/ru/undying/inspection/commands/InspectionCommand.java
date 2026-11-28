package ru.undying.inspection.commands;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import ru.undying.inspection.UndyingInspection;
import ru.undying.inspection.gui.HostGUI;
import ru.undying.inspection.gui.ModGUI;
import ru.undying.inspection.gui.RewardsGUI;
import ru.undying.inspection.gui.StatusGUI;
import ru.undying.inspection.models.InspectionRequest;
import ru.undying.inspection.utils.ChatUtil;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Timestamp;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Collectors;

public class InspectionCommand implements CommandExecutor, TabCompleter {

    private final UndyingInspection plugin;

    public InspectionCommand() {
        this.plugin = UndyingInspection.getInstance();
    }

    private void sendMsg(CommandSender sender, String path) {
        String rawMsg = plugin.getMessagesConfig().getString(path);
        if (rawMsg == null || rawMsg.isEmpty()) {
            plugin.getLogger().warning("Сообщение по пути '" + path + "' не найдено в messages.yml!");
            return;
        }

        String prefix = plugin.getMessagesConfig().getString("prefix", "");
        String[] lines = rawMsg.split("\n");

        for (String line : lines) {
            sender.sendMessage(ChatUtil.format(prefix + line));
        }
    }

    private void sendMsgReplaced(CommandSender sender, String path, String target, String replacement) {
        String rawMsg = plugin.getMessagesConfig().getString(path, "").replace(target, replacement);
        if (rawMsg.isEmpty()) return;

        String prefix = plugin.getMessagesConfig().getString("prefix", "");
        String[] lines = rawMsg.split("\n");

        for (String line : lines) {
            sender.sendMessage(ChatUtil.format(prefix + line));
        }
    }

    private void sendCustomMsg(CommandSender sender, String message) {
        if (message == null || message.isEmpty()) return;
        String prefix = plugin.getMessagesConfig().getString("prefix", "");
        String[] lines = message.split("\n");
        for (String line : lines) {
            sender.sendMessage(ChatUtil.format(prefix + line));
        }
    }

    private boolean isLocked(CommandSender sender) {
        return plugin.getConfig().getBoolean("settings.is_locked", false) && !sender.hasPermission("undyinginspection.mod");
    }

    private void sendHelp(CommandSender sender, boolean isAdminHelp) {
        String path = isAdminHelp ? "help.admin" : "help.player";
        List<String> helpLines = plugin.getMessagesConfig().getStringList(path);

        if (helpLines.isEmpty()) {
            if (isAdminHelp) {
                sender.sendMessage(ChatUtil.format("<gradient:#ffaa00:#ff5500><bold>✦ АДМИН-СПРАВКА ✦</bold></gradient>"));
                sender.sendMessage(ChatUtil.format(" <gold>/inspection lock</gold> - Заморозить/разморозить"));
                sender.sendMessage(ChatUtil.format(" <gold>/inspection mod</gold> - Меню модерации"));
                sender.sendMessage(ChatUtil.format(" <gold>/inspection host</gold> - Меню обхода"));
                sender.sendMessage(ChatUtil.format(" <gold>/inspection start</gold> - Начать обход"));
                sender.sendMessage(ChatUtil.format(" <gold>/inspection setstatus <ник> <статус></gold> - Сменить статус"));
                sender.sendMessage(ChatUtil.format(" <gold>/inspection reload</gold> - Перезагрузка"));
            } else {
                sender.sendMessage(ChatUtil.format("<gradient:#ffaa00:#ff5500><bold>✦ СПРАВКА ПО ОБХОДАМ ✦</bold></gradient>"));
                sender.sendMessage(ChatUtil.format(" <gold>/inspection topic</gold> - Тема обхода"));
                sender.sendMessage(ChatUtil.format(" <gold>/inspection apply <x> <y> <z> <описание></gold> - Подать заявку"));
                sender.sendMessage(ChatUtil.format(" <gold>/inspection status</gold> - Статус заявки"));
                sender.sendMessage(ChatUtil.format(" <gold>/inspection rewards</gold> - Забрать награды"));
            }
            return;
        }

        for (String line : helpLines) {
            sender.sendMessage(ChatUtil.format(line));
        }
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String[] args) {
        if (args.length == 0) {
            sendHelp(sender, false);
            return true;
        }

        String subCommand = args[0].toLowerCase();

        switch (subCommand) {
            case "help":
                boolean isAdmin = args.length > 1 && args[1].equalsIgnoreCase("admin") && (sender.hasPermission("undyinginspection.mod") || sender.hasPermission("undyinginspection.admin"));
                sendHelp(sender, isAdmin);
                return true;

            case "lock":
                if (!sender.hasPermission("undyinginspection.mod")) return true;
                boolean currentLock = plugin.getConfig().getBoolean("settings.is_locked", false);
                plugin.getConfig().set("settings.is_locked", !currentLock);
                plugin.saveConfig();

                if (!currentLock) {
                    sendMsg(sender, "lock.enabled");
                } else {
                    sendMsg(sender, "lock.disabled");
                }
                return true;

            case "topic":
                if (!sender.hasPermission("undyinginspection.player")) return true;
                String currentTopic = plugin.getConfig().getString("settings.current_topic", "Не установлена");
                if (currentTopic.equals("Не установлена")) {
                    sendMsg(sender, "topic.not_set");
                } else {
                    sendMsgReplaced(sender, "topic.current", "{topic}", currentTopic);
                }
                return true;

            case "settopic":
                if (!sender.hasPermission("undyinginspection.mod")) return true;
                if (args.length < 2) {
                    sendCustomMsg(sender, "<red>Использование: /inspection settopic <тема></red>");
                    return true;
                }
                String newTopic = String.join(" ", Arrays.copyOfRange(args, 1, args.length));
                plugin.getConfig().set("settings.current_topic", newTopic);
                plugin.saveConfig();
                sendMsgReplaced(sender, "topic.updated", "{topic}", newTopic);
                return true;

            case "setstatus":
                if (!sender.hasPermission("undyinginspection.mod")) return true;
                if (args.length < 3) {
                    sendCustomMsg(sender, "<red>Использование: /inspection setstatus <ник> <PENDING|APPROVED|REJECTED|VISITED> [причина]</red>");
                    return true;
                }
                String targetName = args[1];
                String newStatus = args[2].toUpperCase();

                if (!List.of("PENDING", "APPROVED", "REJECTED", "VISITED").contains(newStatus)) {
                    sendMsg(sender, "mod.invalid_status");
                    return true;
                }

                String statusReason = args.length > 3 ? String.join(" ", Arrays.copyOfRange(args, 3, args.length)) : null;

                plugin.getDatabaseManager().getAllRequests().thenAccept(reqs -> {
                    InspectionRequest req = reqs.stream().filter(r -> r.getPlayerName().equalsIgnoreCase(targetName)).findFirst().orElse(null);
                    if (req == null) {
                        sendMsgReplaced(sender, "mod.request_not_found", "{player}", targetName);
                        return;
                    }
                    plugin.getDatabaseManager().updateRequestStatus(req.getUuid(), newStatus, statusReason).thenRun(() -> {
                        String msg = plugin.getMessagesConfig().getString("mod.status_changed", "")
                                .replace("{player}", targetName)
                                .replace("{status}", newStatus);
                        sendCustomMsg(sender, msg);
                    });
                });
                return true;

            case "reload":
                if (!sender.hasPermission("undyinginspection.admin")) return true;
                plugin.reloadConfig();
                plugin.getGuiConfig().load();
                plugin.reloadMessagesConfig();
                sendCustomMsg(sender, "<green>Конфигурации плагина (config.yml, gui.yml, messages.yml) перезагружены.</green>");
                return true;

            case "mod":
                if (!sender.hasPermission("undyinginspection.mod")) return true;
                if (sender instanceof Player p) {
                    new ModGUI(p).open();
                }
                return true;

            case "host":
                if (!sender.hasPermission("undyinginspection.host")) return true;
                if (sender instanceof Player p) {
                    new HostGUI(p).open();
                }
                return true;

            case "start":
                if (!sender.hasPermission("undyinginspection.host")) return true;

                // Включаем BossBar
                plugin.getBossBarManager().startSession();

                // Трансляция объявления о начале в чат
                String topic = plugin.getConfig().getString("settings.current_topic", "Не установлена");
                List<String> broadcastLines = plugin.getMessagesConfig().getStringList("inspection.start_broadcast");
                for (String line : broadcastLines) {
                    Bukkit.broadcast(ChatUtil.format(line.replace("{topic}", topic)));
                }

                sendCustomMsg(sender, "<green>Обход построек официально запущен!</green>");
                return true;

            case "status":
                if (!(sender instanceof Player p)) return true;
                if (!p.hasPermission("undyinginspection.player")) return true;
                new StatusGUI(p).open();
                return true;

            case "apply":
                if (!(sender instanceof Player p)) return true;
                if (!p.hasPermission("undyinginspection.player")) return true;

                if (isLocked(p)) {
                    sendMsg(p, "apply.frozen");
                    return true;
                }

                if (args.length < 5) {
                    sendMsg(p, "apply.invalid_coords");
                    return true;
                }

                try {
                    double x = Double.parseDouble(args[1]);
                    double y = Double.parseDouble(args[2]);
                    double z = Double.parseDouble(args[3]);

                    StringBuilder descBuilder = new StringBuilder();
                    for (int i = 4; i < args.length; i++) {
                        descBuilder.append(args[i]).append(" ");
                    }
                    String description = descBuilder.toString().trim();
                    String worldName = p.getWorld().getName();

                    plugin.getDatabaseManager().isBanned(p.getUniqueId()).thenAccept(banned -> {
                        if (banned) {
                            getBanDetails(p.getUniqueId(), banDetails -> {
                                String msg = plugin.getMessagesConfig().getString("apply.banned", "")
                                        .replace("{reason}", banDetails[0])
                                        .replace("{expires}", banDetails[1]);
                                sendCustomMsg(p, msg);
                            });
                            return;
                        }
                        plugin.getDatabaseManager().getRequest(p.getUniqueId()).thenAccept(existing -> {
                            if (existing != null) {
                                sendMsg(p, "apply.already_exists");
                                return;
                            }
                            InspectionRequest req = new InspectionRequest(p.getUniqueId(), p.getName(), description, worldName, x, y, z, 0f, 0f, "PENDING", null);
                            plugin.getDatabaseManager().saveRequest(req).thenRun(() -> {
                                sendMsgReplaced(p, "apply.success", "{description}", description);
                            });
                        });
                    });
                } catch (NumberFormatException e) {
                    sendMsg(p, "apply.invalid_coords");
                }
                return true;

            case "reapply":
                if (!(sender instanceof Player p)) return true;
                if (!p.hasPermission("undyinginspection.player")) return true;

                if (isLocked(p)) {
                    sendMsg(p, "apply.frozen");
                    return true;
                }

                if (args.length < 4) {
                    sendCustomMsg(sender, "<red>Использование: /inspection reapply <x> <y> <z> [описание]</red>");
                    return true;
                }

                try {
                    double newX = Double.parseDouble(args[1]);
                    double newY = Double.parseDouble(args[2]);
                    double newZ = Double.parseDouble(args[3]);

                    StringBuilder newDescBuilder = new StringBuilder();
                    for (int i = 4; i < args.length; i++) {
                        newDescBuilder.append(args[i]).append(" ");
                    }
                    String newDesc = newDescBuilder.toString().trim();
                    String worldName = p.getWorld().getName();

                    plugin.getDatabaseManager().getRequest(p.getUniqueId()).thenAccept(existing -> {
                        if (existing == null) {
                            sendMsg(p, "apply.no_request");
                            return;
                        }

                        String finalDesc = newDesc.isEmpty() ? existing.getDescription() : newDesc;
                        InspectionRequest updated = new InspectionRequest(p.getUniqueId(), p.getName(), finalDesc, worldName, newX, newY, newZ, 0f, 0f, "PENDING", null);

                        plugin.getDatabaseManager().saveRequest(updated).thenRun(() -> sendMsg(p, "apply.reapply"));
                    });
                } catch (NumberFormatException e) {
                    sendMsg(p, "apply.invalid_coords");
                }
                return true;

            case "cancel":
                if (!(sender instanceof Player p)) return true;
                if (!p.hasPermission("undyinginspection.player")) return true;

                if (isLocked(p)) {
                    sendMsg(p, "apply.frozen");
                    return true;
                }

                plugin.getDatabaseManager().getRequest(p.getUniqueId()).thenAccept(existing -> {
                    if (existing == null) {
                        sendMsg(p, "apply.no_request");
                        return;
                    }
                    plugin.getDatabaseManager().deleteRequest(p.getUniqueId()).thenRun(() -> sendMsg(p, "apply.canceled"));
                });
                return true;

            case "rewards":
                if (!(sender instanceof Player p)) return true;
                if (!p.hasPermission("undyinginspection.player")) return true;
                new RewardsGUI(p).open();
                return true;

            case "ban":
                if (!sender.hasPermission("undyinginspection.mod")) return true;
                if (args.length < 4) {
                    sendCustomMsg(sender, "<red>Использование: /inspection ban <ник> <дни> <причина></red>");
                    return true;
                }
                Player targetPlayer = Bukkit.getPlayer(args[1]);
                if (targetPlayer == null) {
                    sendCustomMsg(sender, "<red>Игрок не найден или оффлайн.</red>");
                    return true;
                }
                try {
                    int days = Integer.parseInt(args[2]);
                    String banReason = String.join(" ", Arrays.copyOfRange(args, 3, args.length));
                    Timestamp expiresAt = new Timestamp(System.currentTimeMillis() + ((long) days * 24 * 60 * 60 * 1000));

                    CompletableFuture.runAsync(() -> {
                        String sql = "INSERT OR REPLACE INTO inspection_bans (uuid, player_name, reason, banned_by, expires_at) VALUES (?, ?, ?, ?, ?)";
                        try (Connection conn = DriverManager.getConnection("jdbc:sqlite:" + plugin.getDataFolder() + "/database.db");
                             PreparedStatement pstmt = conn.prepareStatement(sql)) {
                            pstmt.setString(1, targetPlayer.getUniqueId().toString());
                            pstmt.setString(2, targetPlayer.getName());
                            pstmt.setString(3, banReason);
                            pstmt.setString(4, sender.getName());
                            pstmt.setTimestamp(5, expiresAt);
                            pstmt.executeUpdate();
                            sendCustomMsg(sender, "<green>Игрок " + targetPlayer.getName() + " заблокирован на " + days + " дней.</green>");
                        } catch (Exception e) {
                            plugin.getLogger().severe("Ban error: " + e.getMessage());
                        }
                    });
                } catch (NumberFormatException e) {
                    sendCustomMsg(sender, "<red>Количество дней должно быть числом.</red>");
                }
                return true;

            case "unban":
                if (!sender.hasPermission("undyinginspection.mod")) return true;
                if (args.length < 2) {
                    sendCustomMsg(sender, "<red>Использование: /inspection unban <ник></red>");
                    return true;
                }
                Player unbanTarget = Bukkit.getPlayer(args[1]);
                if (unbanTarget == null) {
                    sendCustomMsg(sender, "<red>Игрок не найден или оффлайн.</red>");
                    return true;
                }
                CompletableFuture.runAsync(() -> {
                    String sql = "DELETE FROM inspection_bans WHERE uuid = ?";
                    try (Connection conn = DriverManager.getConnection("jdbc:sqlite:" + plugin.getDataFolder() + "/database.db");
                         PreparedStatement pstmt = conn.prepareStatement(sql)) {
                        pstmt.setString(1, unbanTarget.getUniqueId().toString());
                        pstmt.executeUpdate();
                        sendCustomMsg(sender, "<green>Блок с игрока " + unbanTarget.getName() + " снят.</green>");
                    } catch (Exception e) {
                        plugin.getLogger().severe("Unban error: " + e.getMessage());
                    }
                });
                return true;

            default:
                sendMsg(sender, "errors.unknown_command");
                return true;
        }
    }

    private void getBanDetails(java.util.UUID uuid, java.util.function.Consumer<String[]> callback) {
        CompletableFuture.runAsync(() -> {
            String sql = "SELECT reason, expires_at FROM inspection_bans WHERE uuid = ?";
            try (Connection conn = DriverManager.getConnection("jdbc:sqlite:" + plugin.getDataFolder() + "/database.db");
                 PreparedStatement pstmt = conn.prepareStatement(sql)) {
                pstmt.setString(1, uuid.toString());
                try (ResultSet rs = pstmt.executeQuery()) {
                    if (rs.next()) {
                        String reason = rs.getString("reason");
                        Timestamp expires = rs.getTimestamp("expires_at");
                        String formattedDate = new SimpleDateFormat("yyyy-MM-dd HH:mm").format(expires);
                        callback.accept(new String[]{reason, formattedDate});
                        return;
                    }
                }
            } catch (Exception e) {
                plugin.getLogger().severe("Error fetching ban details: " + e.getMessage());
            }
            callback.accept(new String[]{"Не указана", "Никогда"});
        });
    }

    @Override
    public @Nullable List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command, @NotNull String alias, @NotNull String[] args) {
        List<String> completions = new ArrayList<>();
        if (args.length == 1) {
            List<String> cmds = new ArrayList<>(Arrays.asList("help", "topic", "status", "apply", "reapply", "cancel", "rewards"));
            if (sender.hasPermission("undyinginspection.mod")) {
                cmds.addAll(Arrays.asList("lock", "mod", "settopic", "setstatus", "ban", "unban"));
            }
            if (sender.hasPermission("undyinginspection.host")) {
                cmds.addAll(Arrays.asList("host", "start"));
            }
            if (sender.hasPermission("undyinginspection.admin")) {
                cmds.add("reload");
            }
            completions.addAll(cmds.stream().filter(s -> s.startsWith(args[0].toLowerCase())).collect(Collectors.toList()));
        } else if (args.length == 2 && args[0].equalsIgnoreCase("help")) {
            if (sender.hasPermission("undyinginspection.mod") || sender.hasPermission("undyinginspection.admin")) {
                if ("admin".startsWith(args[1].toLowerCase())) {
                    completions.add("admin");
                }
            }
        } else if (args.length == 2 && args[0].equalsIgnoreCase("setstatus")) {
            if (sender.hasPermission("undyinginspection.mod")) {
                Bukkit.getOnlinePlayers().forEach(p -> completions.add(p.getName()));
            }
        } else if (args.length == 3 && args[0].equalsIgnoreCase("setstatus")) {
            if (sender.hasPermission("undyinginspection.mod")) {
                List<String> statuses = Arrays.asList("PENDING", "APPROVED", "REJECTED", "VISITED");
                completions.addAll(statuses.stream().filter(s -> s.startsWith(args[2].toUpperCase())).collect(Collectors.toList()));
            }
        } else if (args.length >= 2 && args.length <= 4 && (args[0].equalsIgnoreCase("apply") || args[0].equalsIgnoreCase("reapply"))) {
            if (sender instanceof Player p) {
                if (args.length == 2) completions.add(String.valueOf(p.getLocation().getBlockX()));
                if (args.length == 3) completions.add(String.valueOf(p.getLocation().getBlockY()));
                if (args.length == 4) completions.add(String.valueOf(p.getLocation().getBlockZ()));
            }
        }
        return completions;
    }
}