package com.undyingworld.undyingfeatures.modules;

import com.undyingworld.undyingfeatures.UndyingFeatures;
import com.undyingworld.undyingfeatures.utils.MessageUtil;
import org.bukkit.Bukkit;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class ScaleModule implements FeatureModule, CommandExecutor, TabCompleter, Listener {

    private final UndyingFeatures plugin;
    private final Map<UUID, Double> scaleCache = new ConcurrentHashMap<>();

    private double minScaleCache;
    private double maxScaleCache;

    private static final Attribute SCALE_ATTR = getScaleAttribute();

    public ScaleModule(UndyingFeatures plugin) {
        this.plugin = plugin;
    }

    // Аудит: Безопасное получение атрибута через Реестр или Рефлексию (иммунно к изменениям API)
    private static Attribute getScaleAttribute() {
        // 1. Попытка через Registry (Paper 1.21.2+)
        try {
            return org.bukkit.Registry.ATTRIBUTE.get(org.bukkit.NamespacedKey.minecraft("scale"));
        } catch (Throwable ignored) {}

        // 2. Попытка получить статичное поле SCALE (Paper 1.21 - 1.21.1)
        try {
            return (Attribute) Attribute.class.getField("SCALE").get(null);
        } catch (Throwable ignored) {}

        // 3. Попытка получить статичное поле GENERIC_SCALE (1.20.6 и ниже)
        try {
            return (Attribute) Attribute.class.getField("GENERIC_SCALE").get(null);
        } catch (Throwable ignored) {}

        return null;
    }

    @Override
    public void onEnable() {
        if (plugin.getCommand("uscale") != null) {
            plugin.getCommand("uscale").setExecutor(this);
            plugin.getCommand("uscale").setTabCompleter(this);
        } else {
            plugin.getLogger().severe("Команда uscale не зарегистрирована в plugin.yml!");
        }
        Bukkit.getPluginManager().registerEvents(this, plugin);
        loadConfigCache();
    }

    public void loadConfigCache() {
        this.minScaleCache = plugin.getConfigManager().getConfig("config.yml").getDouble("modules.scale.min-value", 0.5);
        this.maxScaleCache = plugin.getConfigManager().getConfig("config.yml").getDouble("modules.scale.max-value", 1.25);
    }

    @Override
    public void onDisable() {
        scaleCache.clear();
    }

    @Override
    public String getModuleName() {
        return "ScaleModule";
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, String[] args) {
        if (args.length == 0) {
            sender.sendMessage(MessageUtil.parse("scale.usage"));
            return true;
        }

        if (args.length == 2 && args[0].equalsIgnoreCase("reset")) {
            if (!sender.hasPermission("undyingfeatures.scale.others")) {
                sender.sendMessage(MessageUtil.parse("general.no_permission"));
                return true;
            }
            Player target = Bukkit.getPlayer(args[1]);
            if (target == null || !target.isOnline()) {
                sender.sendMessage(MessageUtil.parse("scale.player_not_found"));
                return true;
            }
            setPlayerScale(target, 1.0);
            sender.sendMessage(MessageUtil.parseRaw(MessageUtil.getRawString("scale.reset_other").replace("<player>", target.getName())));
            target.sendMessage(MessageUtil.parse("scale.reset_by_admin"));
            return true;
        }

        if (args.length == 3 && args[0].equalsIgnoreCase("change")) {
            if (!sender.hasPermission("undyingfeatures.scale.others")) {
                sender.sendMessage(MessageUtil.parse("general.no_permission"));
                return true;
            }
            Player target = Bukkit.getPlayer(args[1]);
            if (target == null || !target.isOnline()) {
                sender.sendMessage(MessageUtil.parse("scale.player_not_found"));
                return true;
            }
            try {
                double scale = Double.parseDouble(args[2]);
                if (Double.isNaN(scale) || Double.isInfinite(scale) || scale <= 0) {
                    sender.sendMessage(MessageUtil.parse("scale.invalid_number"));
                    return true;
                }
                setPlayerScale(target, scale);

                sender.sendMessage(MessageUtil.parseRaw(MessageUtil.getRawString("scale.changed_other")
                        .replace("<player>", target.getName())
                        .replace("<scale>", String.valueOf(scale))));
                target.sendMessage(MessageUtil.parseRaw(MessageUtil.getRawString("scale.changed_by_admin")
                        .replace("<scale>", String.valueOf(scale))));
            } catch (NumberFormatException e) {
                sender.sendMessage(MessageUtil.parse("scale.invalid_number"));
            }
            return true;
        }

        if (!(sender instanceof Player player)) {
            sender.sendMessage("Из консоли используйте: /uscale change <игрок> <размер> или /uscale reset <игрок>");
            return true;
        }

        if (!player.hasPermission("undyingfeatures.scale")) {
            player.sendMessage(MessageUtil.parse("general.no_permission"));
            return true;
        }

        if (args.length == 1) {
            if (args[0].equalsIgnoreCase("reset")) {
                setPlayerScale(player, 1.0);
                player.sendMessage(MessageUtil.parse("scale.reset"));
                return true;
            }

            try {
                double scale = Double.parseDouble(args[0]);

                if (Double.isNaN(scale) || Double.isInfinite(scale) || scale <= 0) {
                    player.sendMessage(MessageUtil.parse("scale.invalid_number"));
                    return true;
                }

                if (!player.hasPermission("undyingfeatures.scale.bypass") && (scale < minScaleCache || scale > maxScaleCache)) {
                    String rawMsg = MessageUtil.getRawString("scale.out_of_bounds");
                    String formatted = rawMsg.replace("<min>", String.valueOf(minScaleCache)).replace("<max>", String.valueOf(maxScaleCache));
                    player.sendMessage(MessageUtil.parseRaw(formatted));
                    return true;
                }

                setPlayerScale(player, scale);
                String rawMsg = MessageUtil.getRawString("scale.success");
                String formatted = rawMsg.replace("<scale>", String.valueOf(scale));
                player.sendMessage(MessageUtil.parseRaw(formatted));
            } catch (NumberFormatException e) {
                player.sendMessage(MessageUtil.parse("scale.invalid_number"));
            }
            return true;
        }

        player.sendMessage(MessageUtil.parse("scale.usage"));
        return true;
    }

    @Override
    public @Nullable List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command, @NotNull String alias, @NotNull String[] args) {
        List<String> completions = new ArrayList<>();

        if (args.length == 1) {
            if (sender instanceof Player) completions.add("reset");
            if (sender.hasPermission("undyingfeatures.scale.others")) {
                completions.add("change");
                completions.add("reset");
            }
            if (sender instanceof Player) {
                completions.add("0.5");
                completions.add("1.0");
                completions.add("1.5");
            }
        } else if (args.length == 2 && (args[0].equalsIgnoreCase("change") || args[0].equalsIgnoreCase("reset"))) {
            if (sender.hasPermission("undyingfeatures.scale.others")) {
                for (Player p : Bukkit.getOnlinePlayers()) {
                    if (p.getName().toLowerCase().startsWith(args[1].toLowerCase())) {
                        completions.add(p.getName());
                    }
                }
            }
        } else if (args.length == 3 && args[0].equalsIgnoreCase("change")) {
            if (sender.hasPermission("undyingfeatures.scale.others")) {
                completions.add("0.5");
                completions.add("1.0");
                completions.add("2.0");
                completions.add("5.0");
            }
        }

        return completions;
    }

    private void setPlayerScale(Player player, double scale) {
        scaleCache.put(player.getUniqueId(), scale);
        // Аудит: Изоляция применения размера строго в поток сущности (Folia safe)
        player.getScheduler().run(plugin, task -> applyScale(player, scale), null);
        saveScaleAsync(player.getUniqueId().toString(), scale);
    }

    private void applyScale(Player player, double value) {
        if (SCALE_ATTR != null) {
            AttributeInstance attr = player.getAttribute(SCALE_ATTR);
            if (attr != null) {
                attr.setBaseValue(value);
            }
        }
    }

    @EventHandler
    public void onPlayerJoin(PlayerJoinEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();

        plugin.getServer().getAsyncScheduler().runNow(plugin, task -> {
            double scale = 1.0;
            String query = "SELECT scale_value FROM user_profiles WHERE uuid = ?";
            try (Connection conn = plugin.getDatabaseManager().getConnection();
                 PreparedStatement ps = conn.prepareStatement(query)) {
                ps.setString(1, uuid.toString());
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        scale = rs.getDouble("scale_value");
                    }
                }
            } catch (SQLException e) {
                plugin.getLogger().severe("Ошибка при загрузке размера игрока: " + e.getMessage());
            }

            final double finalScale = scale;

            Player onlinePlayer = Bukkit.getPlayer(uuid);
            if (onlinePlayer != null && onlinePlayer.isOnline()) {
                onlinePlayer.getScheduler().run(plugin, t -> {
                    if (!onlinePlayer.isOnline()) return;

                    boolean hasBypass = onlinePlayer.hasPermission("undyingfeatures.scale.bypass");
                    double checkedScale = finalScale;

                    if (Double.isNaN(checkedScale) || Double.isInfinite(checkedScale) || checkedScale <= 0) {
                        checkedScale = 1.0;
                    } else if (!hasBypass) {
                        if (checkedScale < minScaleCache) checkedScale = minScaleCache;
                        else if (checkedScale > maxScaleCache) checkedScale = maxScaleCache;
                    }

                    if (checkedScale != 1.0 && !onlinePlayer.hasPermission("undyingfeatures.scale")) {
                        checkedScale = 1.0;
                        saveScaleAsync(uuid.toString(), 1.0);
                        onlinePlayer.sendMessage(MessageUtil.parse("scale.revoked"));
                    }

                    scaleCache.put(uuid, checkedScale);
                    applyScale(onlinePlayer, checkedScale);
                }, null);
            }
        });
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerRespawn(PlayerRespawnEvent event) {
        Player player = event.getPlayer();
        Double cachedScale = scaleCache.get(player.getUniqueId());
        if (cachedScale != null && cachedScale != 1.0) {
            player.getScheduler().runDelayed(plugin, task -> {
                if (player.isOnline()) applyScale(player, cachedScale);
            }, null, 1L);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlayerChangeWorld(PlayerChangedWorldEvent event) {
        Player player = event.getPlayer();
        Double cachedScale = scaleCache.get(player.getUniqueId());
        if (cachedScale != null && cachedScale != 1.0) {
            if (!player.hasPermission("undyingfeatures.scale")) {
                setPlayerScale(player, 1.0);
                player.sendMessage(MessageUtil.parse("scale.revoked"));
            } else {
                player.getScheduler().runDelayed(plugin, task -> {
                    if (player.isOnline()) applyScale(player, cachedScale);
                }, null, 1L);
            }
        }
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        scaleCache.remove(event.getPlayer().getUniqueId());
    }

    private void saveScaleAsync(String uuid, double scale) {
        plugin.getServer().getAsyncScheduler().runNow(plugin, task -> {
            String query = "INSERT INTO user_profiles (uuid, scale_value) VALUES (?, ?) ON CONFLICT(uuid) DO UPDATE SET scale_value = ?";
            try (Connection conn = plugin.getDatabaseManager().getConnection();
                 PreparedStatement ps = conn.prepareStatement(query)) {
                ps.setString(1, uuid);
                ps.setDouble(2, scale);
                ps.setDouble(3, scale);
                ps.executeUpdate();
            } catch (SQLException e) {
                plugin.getLogger().severe("Ошибка при сохранении размера в БД: " + e.getMessage());
            }
        });
    }
}