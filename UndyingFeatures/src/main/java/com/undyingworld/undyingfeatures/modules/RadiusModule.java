package com.undyingworld.undyingfeatures.modules;

import com.undyingworld.undyingfeatures.UndyingFeatures;
import com.undyingworld.undyingfeatures.utils.MessageUtil;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class RadiusModule implements FeatureModule, CommandExecutor, Listener {

    private final UndyingFeatures plugin;
    private final Set<UUID> activePlayers = ConcurrentHashMap.newKeySet();
    private final Map<UUID, Long> commandCooldowns = new ConcurrentHashMap<>();

    private int cachedDistance;
    private double cachedMaxSpeedSq;
    private List<String> cachedDisabledWorlds;
    private static final long COOLDOWN_MS = 5000L;

    public RadiusModule(UndyingFeatures plugin) {
        this.plugin = plugin;
    }

    @Override
    public void onEnable() {
        if (plugin.getCommand("uradius") != null) {
            plugin.getCommand("uradius").setExecutor(this);
        }
        Bukkit.getPluginManager().registerEvents(this, plugin);
        loadConfigCache();
    }

    @Override
    public void onDisable() {
        for (UUID uuid : activePlayers) {
            Player player = Bukkit.getPlayer(uuid);
            if (player != null && player.isOnline()) {
                player.setViewDistance(-1);
            }
        }
        activePlayers.clear();
        commandCooldowns.clear();
    }

    @Override
    public String getModuleName() {
        return "RadiusModule";
    }

    public void loadConfigCache() {
        int rawDistance = plugin.getConfigManager().getConfig("config.yml").getInt("modules.radius.distance", 16);
        this.cachedDistance = Math.min(32, Math.max(2, rawDistance));
        this.cachedMaxSpeedSq = plugin.getConfigManager().getConfig("config.yml").getDouble("modules.radius.max-speed-squared-per-tick", 4.0);
        this.cachedDisabledWorlds = plugin.getConfigManager().getConfig("config.yml").getStringList("modules.radius.disabled-worlds");
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("Команда доступна только игрокам.");
            return true;
        }

        if (!player.hasPermission("undyingfeatures.radius")) {
            player.sendMessage(MessageUtil.parse("general.no_permission"));
            return true;
        }

        UUID uuid = player.getUniqueId();
        long now = System.currentTimeMillis();

        if (now - commandCooldowns.getOrDefault(uuid, 0L) < COOLDOWN_MS) {
            player.sendMessage(MessageUtil.parseRaw("<red>Пожалуйста, подождите несколько секунд перед сменой радиуса."));
            return true;
        }

        if (activePlayers.contains(uuid)) {
            commandCooldowns.put(uuid, now);
            disableRadius(player, true);
            player.sendMessage(MessageUtil.parse("radius.disabled"));
        } else {
            if (cachedDisabledWorlds.contains(player.getWorld().getName())) {
                player.sendMessage(MessageUtil.parse("radius.world_disabled"));
                return true;
            }
            commandCooldowns.put(uuid, now);
            enableRadius(player, true);
            player.sendMessage(MessageUtil.parse("radius.enabled"));
        }

        return true;
    }

    @EventHandler
    public void onPlayerJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        UUID uuid = player.getUniqueId();

        plugin.getServer().getAsyncScheduler().runNow(plugin, task -> {
            String query = "SELECT radius_enabled FROM user_profiles WHERE uuid = ?";
            boolean isEnabled = false;

            try (Connection conn = plugin.getDatabaseManager().getConnection();
                 PreparedStatement ps = conn.prepareStatement(query)) {
                ps.setString(1, uuid.toString());
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        isEnabled = rs.getBoolean("radius_enabled");
                    }
                }
            } catch (SQLException e) {
                plugin.getLogger().severe("Ошибка загрузки radius для " + player.getName() + ": " + e.getMessage());
            }

            if (isEnabled) {
                player.getScheduler().runDelayed(plugin, t -> {
                    if (!player.isOnline()) return;

                    if (!player.hasPermission("undyingfeatures.radius")) {
                        disableRadius(player, true);
                        return;
                    }

                    if (cachedDisabledWorlds.contains(player.getWorld().getName())) {
                        disableRadius(player, true);
                        player.sendMessage(MessageUtil.parse("radius.world_disabled"));
                    } else {
                        enableRadius(player, false);
                    }
                }, null, 60L);
            }
        });
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        activePlayers.remove(uuid);
        commandCooldowns.remove(uuid);
    }

    @EventHandler
    public void onPlayerChangeWorld(PlayerChangedWorldEvent event) {
        Player player = event.getPlayer();
        if (!activePlayers.contains(player.getUniqueId())) return;

        if (cachedDisabledWorlds.contains(player.getWorld().getName())) {
            disableRadius(player, true);
            player.sendMessage(MessageUtil.parse("radius.world_disabled"));
        }
    }

    @EventHandler
    public void onPlayerMove(PlayerMoveEvent event) {
        if (!event.hasChangedPosition()) return;

        Player player = event.getPlayer();
        if (!activePlayers.contains(player.getUniqueId())) return;

        Location from = event.getFrom();
        Location to = event.getTo();

        if (from.distanceSquared(to) > cachedMaxSpeedSq) {
            disableRadius(player, true);
            player.sendMessage(MessageUtil.parse("radius.speed_limit"));
        }
    }

    private void enableRadius(Player player, boolean updateDb) {
        player.setViewDistance(cachedDistance);
        activePlayers.add(player.getUniqueId());

        if (updateDb) {
            updateDatabase(player.getUniqueId(), true);
        }
    }

    private void disableRadius(Player player, boolean updateDb) {
        player.setViewDistance(-1);
        activePlayers.remove(player.getUniqueId());

        if (updateDb) {
            updateDatabase(player.getUniqueId(), false);
        }
    }

    private void updateDatabase(UUID uuid, boolean state) {
        plugin.getServer().getAsyncScheduler().runNow(plugin, task -> {
            String query = "INSERT INTO user_profiles (uuid, radius_enabled) VALUES (?, ?) ON CONFLICT(uuid) DO UPDATE SET radius_enabled = ?";
            try (Connection conn = plugin.getDatabaseManager().getConnection();
                 PreparedStatement ps = conn.prepareStatement(query)) {
                ps.setString(1, uuid.toString());
                ps.setBoolean(2, state);
                ps.setBoolean(3, state);
                ps.executeUpdate();
            } catch (SQLException e) {
                plugin.getLogger().severe("Ошибка при сохранении radius в БД: " + e.getMessage());
            }
        });
    }
}