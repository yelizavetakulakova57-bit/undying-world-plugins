package com.undyingworld.undyingfeatures.modules;

import com.undyingworld.undyingfeatures.UndyingFeatures;
import com.undyingworld.undyingfeatures.utils.MessageUtil;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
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
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class TorchModule implements FeatureModule, CommandExecutor, Listener {

    private final UndyingFeatures plugin;
    private final Map<UUID, Location> activePlayers = new ConcurrentHashMap<>();
    private BlockData lightData;

    public TorchModule(UndyingFeatures plugin) {
        this.plugin = plugin;
    }

    @Override
    public void onEnable() {
        if (plugin.getCommand("utorch") != null) {
            plugin.getCommand("utorch").setExecutor(this);
        }
        Bukkit.getPluginManager().registerEvents(this, plugin);

        int level = plugin.getConfigManager().getConfig("config.yml").getInt("modules.torch.light-level", 15);
        this.lightData = Bukkit.createBlockData(Material.LIGHT, "[level=" + level + "]");
    }

    @Override
    public void onDisable() {
        for (Map.Entry<UUID, Location> entry : activePlayers.entrySet()) {
            Player player = Bukkit.getPlayer(entry.getKey());
            if (player != null && player.isOnline()) {
                clearLight(player, entry.getValue());
            }
        }
        activePlayers.clear();
    }

    @Override
    public String getModuleName() {
        return "TorchModule";
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) return true;

        if (!player.hasPermission("undyingfeatures.torch")) {
            player.sendMessage(MessageUtil.parse("general.no_permission"));
            return true;
        }

        UUID uuid = player.getUniqueId();
        if (activePlayers.containsKey(uuid)) {
            disableTorch(player);
            player.sendMessage(MessageUtil.parse("torch.disabled"));
        } else {
            enableTorch(player);
            player.sendMessage(MessageUtil.parse("torch.enabled"));
        }
        return true;
    }

    private void enableTorch(Player player) {
        Location loc = getValidLightLocation(player.getLocation());
        if (loc != null) {
            activePlayers.put(player.getUniqueId(), loc);
            sendLight(player, loc);
        } else {
            activePlayers.put(player.getUniqueId(), player.getLocation());
        }
        saveStateAsync(player.getUniqueId(), true);
    }

    private void disableTorch(Player player) {
        Location oldLoc = activePlayers.remove(player.getUniqueId());
        if (oldLoc != null) {
            clearLight(player, oldLoc);
        }
        saveStateAsync(player.getUniqueId(), false);
    }

    @EventHandler
    public void onPlayerJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        UUID uuid = player.getUniqueId();

        plugin.getServer().getAsyncScheduler().runNow(plugin, task -> {
            boolean enabled = false;
            try (Connection conn = plugin.getDatabaseManager().getConnection();
                 PreparedStatement ps = conn.prepareStatement("SELECT torch_enabled FROM user_profiles WHERE uuid = ?")) {
                ps.setString(1, uuid.toString());
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) enabled = rs.getBoolean("torch_enabled");
                }
            } catch (SQLException ignored) {}

            if (enabled) {
                player.getScheduler().run(plugin, t -> {
                    if (!player.isOnline()) return;

                    if (!player.hasPermission("undyingfeatures.torch")) {
                        saveStateAsync(uuid, false);
                        return;
                    }

                    Location loc = getValidLightLocation(player.getLocation());
                    if (loc != null) {
                        activePlayers.put(uuid, loc);
                        sendLight(player, loc);
                    } else {
                        activePlayers.put(uuid, player.getLocation());
                    }
                }, null);
            }
        });
    }

    @EventHandler
    public void onPlayerMove(PlayerMoveEvent event) {
        if (!event.hasChangedBlock()) return;

        Player player = event.getPlayer();
        UUID uuid = player.getUniqueId();

        if (!activePlayers.containsKey(uuid)) return;

        Location oldLoc = activePlayers.get(uuid);
        Location newLoc = getValidLightLocation(event.getTo());

        if (newLoc == null) {
            if (oldLoc != null && oldLoc.getWorld() != null) {
                clearLight(player, oldLoc);
                activePlayers.put(uuid, event.getTo());
            }
            return;
        }

        if (oldLoc != null && oldLoc.getWorld() != null
                && oldLoc.getBlockX() == newLoc.getBlockX()
                && oldLoc.getBlockY() == newLoc.getBlockY()
                && oldLoc.getBlockZ() == newLoc.getBlockZ()) {
            return;
        }

        if (oldLoc != null && oldLoc.getWorld() != null) {
            clearLight(player, oldLoc);
        }

        sendLight(player, newLoc);
        activePlayers.put(uuid, newLoc);
    }

    @EventHandler
    public void onPlayerChangeWorld(PlayerChangedWorldEvent event) {
        Player player = event.getPlayer();
        UUID uuid = player.getUniqueId();

        if (!activePlayers.containsKey(uuid)) return;

        Location newLoc = getValidLightLocation(player.getLocation());
        if (newLoc != null) {
            activePlayers.put(uuid, newLoc);
            sendLight(player, newLoc);
        }
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        activePlayers.remove(event.getPlayer().getUniqueId());
    }

    private Location getValidLightLocation(Location loc) {
        Block head = loc.clone().add(0, 1, 0).getBlock();
        if (head.getType().isAir() || head.isReplaceable()) return head.getLocation();

        Block feet = loc.getBlock();
        if (feet.getType().isAir() || feet.isReplaceable()) return feet.getLocation();

        return null;
    }

    private void sendLight(Player player, Location loc) {
        player.sendBlockChange(loc, lightData);
    }

    private void clearLight(Player player, Location loc) {
        if (!loc.isWorldLoaded()) return;
        player.sendBlockChange(loc, loc.getBlock().getBlockData());
    }

    private void saveStateAsync(UUID uuid, boolean enabled) {
        plugin.getServer().getAsyncScheduler().runNow(plugin, task -> {
            String query = "INSERT INTO user_profiles (uuid, torch_enabled) VALUES (?, ?) ON CONFLICT(uuid) DO UPDATE SET torch_enabled = ?";
            try (Connection conn = plugin.getDatabaseManager().getConnection();
                 PreparedStatement ps = conn.prepareStatement(query)) {
                ps.setString(1, uuid.toString());
                ps.setBoolean(2, enabled);
                ps.setBoolean(3, enabled);
                ps.executeUpdate();
            } catch (SQLException ignored) {}
        });
    }
}