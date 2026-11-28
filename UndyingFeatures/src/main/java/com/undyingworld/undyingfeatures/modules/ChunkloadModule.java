package com.undyingworld.undyingfeatures.modules;

import com.undyingworld.undyingfeatures.UndyingFeatures;
import com.undyingworld.undyingfeatures.utils.MessageUtil;
import io.papermc.paper.threadedregions.scheduler.ScheduledTask;
import net.citizensnpcs.api.CitizensAPI;
import net.citizensnpcs.api.npc.NPC;
import net.citizensnpcs.trait.SkinTrait;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.BlockState;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.command.TabCompleter;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class ChunkloadModule implements FeatureModule, CommandExecutor, TabCompleter, Listener {

    private final UndyingFeatures plugin;
    private final Map<UUID, ChunkloadSession> activeSessions = new ConcurrentHashMap<>();
    private final Set<UUID> pendingTasks = ConcurrentHashMap.newKeySet();
    private ScheduledTask tickerTask;

    public ChunkloadModule(UndyingFeatures plugin) {
        this.plugin = plugin;
    }

    // Динамический поиск атрибута для обхода конфликта версий API
    private static final Attribute SCALE_ATTR = getScaleAttribute();

    private static Attribute getScaleAttribute() {
        try {
            for (Attribute attr : Attribute.values()) {
                if (attr.name().equals("SCALE") || attr.name().equals("GENERIC_SCALE")) {
                    return attr;
                }
            }
        } catch (Throwable ignored) {}
        return null;
    }

    @Override
    public void onEnable() {
        PluginCommand command = plugin.getCommand("uchunkload");
        if (command != null) {
            command.setExecutor(this);
            command.setTabCompleter(this);
        }
        Bukkit.getPluginManager().registerEvents(this, plugin);

        this.tickerTask = plugin.getServer().getGlobalRegionScheduler().runAtFixedRate(
                plugin,
                new ChunkloadTask(plugin, this),
                20L,
                20L
        );

        plugin.getServer().getGlobalRegionScheduler().runDelayed(plugin, task -> restoreActiveBots(), 60L);
    }

    @Override
    public void onDisable() {
        if (tickerTask != null) {
            tickerTask.cancel();
            tickerTask = null;
        }

        for (ChunkloadSession session : activeSessions.values()) {
            removeChunkTickets(session);
            if (session.getNpc() != null && session.getNpc().isSpawned()) {
                session.getNpc().destroy();
            }
            saveTimeSync(session.getOwnerUuid(), session.getTimeLeftSeconds());
        }
        activeSessions.clear();
    }

    @Override
    public String getModuleName() { return "ChunkloadModule"; }
    public Map<UUID, ChunkloadSession> getActiveSessions() { return activeSessions; }

    @EventHandler
    public void onPlayerJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        UUID uuid = player.getUniqueId();

        if (activeSessions.containsKey(uuid) && !player.hasPermission("undyingfeatures.chunkload")) {
            despawnBot(uuid, true);
        }
    }

    private boolean canPlaceHere(Player player, Location loc) {
        Block block = loc.getBlock();
        BlockState state = block.getState();
        Block placedAgainst = block.getRelative(BlockFace.DOWN);
        ItemStack item = new ItemStack(Material.STONE);

        BlockPlaceEvent event = new BlockPlaceEvent(
                block,
                state,
                placedAgainst,
                item,
                player,
                true,
                EquipmentSlot.HAND
        );

        Bukkit.getPluginManager().callEvent(event);
        return !event.isCancelled();
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, String[] args) {
        if (!(sender instanceof Player player)) return true;

        if (!player.hasPermission("undyingfeatures.chunkload")) {
            player.sendMessage(MessageUtil.parse("general.no_permission"));
            return true;
        }

        if (Bukkit.getPluginManager().getPlugin("Citizens") == null) {
            player.sendMessage(MessageUtil.parse("chunkload.citizens_not_found"));
            return true;
        }

        UUID uuid = player.getUniqueId();

        if (args.length >= 1 && (args[0].equalsIgnoreCase("info") || args[0].equalsIgnoreCase("i"))) {
            handleInfoCommand(player);
            return true;
        }

        if (activeSessions.containsKey(uuid)) {
            ChunkloadSession session = activeSessions.get(uuid);
            int timeLeft = session.getTimeLeftSeconds();
            despawnBot(uuid, true);
            player.sendMessage(MessageUtil.parseRaw(MessageUtil.getRawString("chunkload.despawned").replace("<time>", formatTime(timeLeft))));
            return true;
        }

        if (!canPlaceHere(player, player.getLocation())) {
            player.sendMessage(MessageUtil.parse("chunkload.wg_deny"));
            return true;
        }

        if (pendingTasks.contains(uuid)) {
            player.sendMessage(MessageUtil.parse("chunkload.pending_task"));
            return true;
        }

        pendingTasks.add(uuid);
        plugin.getServer().getAsyncScheduler().runNow(plugin, task -> {
            try {
                int maxTime = plugin.getConfigManager().getConfig("config.yml").getInt("modules.chunkload.max-time-seconds", 18000);
                long now = System.currentTimeMillis();
                int timeLeft = maxTime;
                long lastReset = 0;

                String selectQuery = "SELECT chunkload_time_left, chunkload_last_reset FROM user_profiles WHERE uuid = ?";
                try (Connection conn = plugin.getDatabaseManager().getConnection();
                     PreparedStatement ps = conn.prepareStatement(selectQuery)) {
                    ps.setString(1, uuid.toString());
                    try (ResultSet rs = ps.executeQuery()) {
                        if (rs.next()) {
                            timeLeft = rs.getInt("chunkload_time_left");
                            lastReset = rs.getLong("chunkload_last_reset");
                        }
                    }
                } catch (SQLException ignored) {}

                if (now - lastReset >= 86400000L) {
                    timeLeft = maxTime;
                    lastReset = now;
                    updateResetData(uuid, timeLeft, lastReset);
                }

                if (timeLeft <= 0) {
                    player.sendMessage(MessageUtil.parse("chunkload.no_time"));
                    return;
                }

                final int finalTime = timeLeft;
                plugin.getServer().getRegionScheduler().execute(plugin, player.getLocation(), () -> {
                    if (player.isOnline()) {
                        boolean spawned = spawnBotInternal(uuid, player.getName(), player.getLocation(), finalTime, true);
                        if (spawned) {
                            player.sendMessage(MessageUtil.parseRaw(MessageUtil.getRawString("chunkload.spawned").replace("<time>", formatTime(finalTime))));
                        } else {
                            player.sendMessage(MessageUtil.parse("chunkload.spawn_failed"));
                        }
                    }
                });
            } finally {
                pendingTasks.remove(uuid);
            }
        });
        return true;
    }

    @Override
    public List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command, @NotNull String alias, @NotNull String[] args) {
        if (args.length == 1) {
            if (sender.hasPermission("undyingfeatures.chunkload")) {
                List<String> completions = new ArrayList<>();
                if ("info".startsWith(args[0].toLowerCase())) {
                    completions.add("info");
                }
                return completions;
            }
        }
        return Collections.emptyList();
    }

    private void handleInfoCommand(Player player) {
        UUID uuid = player.getUniqueId();
        int maxTime = plugin.getConfigManager().getConfig("config.yml").getInt("modules.chunkload.max-time-seconds", 18000);

        if (activeSessions.containsKey(uuid)) {
            ChunkloadSession session = activeSessions.get(uuid);
            String raw = MessageUtil.getRawString("chunkload.info_active")
                    .replace("<time>", formatTime(session.getTimeLeftSeconds()))
                    .replace("<world>", session.getWorld() != null ? session.getWorld().getName() : "Unknown")
                    .replace("<coords>", String.format("X: %.0f, Y: %.0f, Z: %.0f", session.getX(), session.getY(), session.getZ()))
                    .replace("<limit>", "1");
            player.sendMessage(MessageUtil.parseRaw(raw));
            return;
        }

        plugin.getServer().getAsyncScheduler().runNow(plugin, task -> {
            long now = System.currentTimeMillis();
            int timeLeft = maxTime;
            long lastReset = 0;

            String selectQuery = "SELECT chunkload_time_left, chunkload_last_reset FROM user_profiles WHERE uuid = ?";
            try (Connection conn = plugin.getDatabaseManager().getConnection();
                 PreparedStatement ps = conn.prepareStatement(selectQuery)) {
                ps.setString(1, uuid.toString());
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        timeLeft = rs.getInt("chunkload_time_left");
                        lastReset = rs.getLong("chunkload_last_reset");
                    }
                }
            } catch (SQLException ignored) {}

            if (now - lastReset >= 86400000L) {
                timeLeft = maxTime;
                lastReset = now;
            }

            final int finalTime = timeLeft;
            final long finalReset = lastReset;

            plugin.getServer().getGlobalRegionScheduler().execute(plugin, () -> {
                Player onlinePlayer = plugin.getServer().getPlayer(uuid);
                if (onlinePlayer == null || !onlinePlayer.isOnline()) return;

                if (finalTime <= 0) {
                    long msUntilReset = 86400000L - (now - finalReset);
                    String cooldown = formatTime((int) (msUntilReset / 1000));
                    onlinePlayer.sendMessage(MessageUtil.parseRaw(MessageUtil.getRawString("chunkload.info_cooldown").replace("<cooldown>", cooldown)));
                } else {
                    onlinePlayer.sendMessage(MessageUtil.parseRaw(MessageUtil.getRawString("chunkload.info_available")
                            .replace("<time>", formatTime(finalTime))
                            .replace("<limit>", "1")));
                }
            });
        });
    }

    private void restoreActiveBots() {
        if (Bukkit.getPluginManager().getPlugin("Citizens") == null) {
            plugin.getLogger().warning("Citizens не найден, активные чанклоадеры не будут восстановлены до следующего перезапуска.");
            return;
        }

        plugin.getServer().getAsyncScheduler().runNow(plugin, task -> {
            String query = "SELECT uuid, chunkload_time_left, chunkload_world, chunkload_x, chunkload_y, chunkload_z " +
                    "FROM user_profiles WHERE chunkload_is_active = TRUE AND chunkload_time_left > 0";

            try (Connection conn = plugin.getDatabaseManager().getConnection();
                 PreparedStatement ps = conn.prepareStatement(query);
                 ResultSet rs = ps.executeQuery()) {

                while (rs.next()) {
                    UUID uuid = UUID.fromString(rs.getString("uuid"));
                    int timeLeft = rs.getInt("chunkload_time_left");
                    String worldName = rs.getString("chunkload_world");
                    double x = rs.getDouble("chunkload_x");
                    double y = rs.getDouble("chunkload_y");
                    double z = rs.getDouble("chunkload_z");

                    World world = Bukkit.getWorld(worldName);
                    if (world != null) {
                        Location loc = new Location(world, x, y, z);
                        OfflinePlayer op = Bukkit.getOfflinePlayer(uuid);
                        String name = op.getName() != null ? op.getName() : "Unknown";
                        plugin.getServer().getRegionScheduler().execute(plugin, loc, () -> {
                            spawnBotInternal(uuid, name, loc, timeLeft, false);
                        });
                    } else {
                        saveStateAsync(uuid, false, null, timeLeft);
                    }
                }
            } catch (SQLException ignored) {}
        });
    }

    private boolean spawnBotInternal(UUID ownerUuid, String ownerName, Location loc, int timeLeft, boolean updateDb) {
        FileConfiguration config = plugin.getConfigManager().getConfig("config.yml");
        String rawName = config.getString("modules.chunkload.npc.name", "<prefix>Чанклоадер %player%").replace("%player%", ownerName);
        String legacyName = LegacyComponentSerializer.legacySection().serialize(MessageUtil.parseRaw(rawName));

        ChunkloadSession session = new ChunkloadSession(
                ownerUuid, null, loc.getWorld().getName(),
                loc.getBlockX() >> 4, loc.getBlockZ() >> 4,
                loc.getX(), loc.getY(), loc.getZ(),
                timeLeft
        );

        addChunkTickets(session);

        NPC npc = CitizensAPI.getNPCRegistry().createNPC(EntityType.PLAYER, legacyName);
        if (!npc.spawn(loc)) {
            // Спавн не удался (например, чанк не готов) — не оставляем висящие чанк-тикеты и пустой NPC.
            removeChunkTickets(session);
            npc.destroy();
            plugin.getLogger().warning("Не удалось заспавнить чанклоадер для " + ownerName + " — тикеты сняты.");
            return false;
        }

        String skinSetting = config.getString("modules.chunkload.npc.skin", "%player%");
        SkinTrait skinTrait = npc.getOrAddTrait(SkinTrait.class);
        skinTrait.setSkinName(skinSetting.replace("%player%", ownerName), true);

        double scale = config.getDouble("modules.chunkload.npc.scale", 0.85);
        if (npc.getEntity() instanceof LivingEntity living) {
            // Исправление вызова старого атрибута с поддержкой обеих версий ядра
            if (SCALE_ATTR != null) {
                AttributeInstance attr = living.getAttribute(SCALE_ATTR);
                if (attr != null) attr.setBaseValue(scale);
            }
        }

        ChunkloadSession activeSession = new ChunkloadSession(
                ownerUuid, npc, loc.getWorld().getName(),
                loc.getBlockX() >> 4, loc.getBlockZ() >> 4,
                loc.getX(), loc.getY(), loc.getZ(),
                timeLeft
        );
        activeSession.setTicketsActive(true);
        activeSessions.put(ownerUuid, activeSession);

        if (updateDb) saveStateAsync(ownerUuid, true, loc, timeLeft);
        return true;
    }

    public void despawnBot(UUID uuid, boolean updateDb) {
        ChunkloadSession session = activeSessions.remove(uuid);
        if (session == null) return;

        if (session.getWorld() != null) {
            Location loc = new Location(session.getWorld(), session.getX(), session.getY(), session.getZ());
            plugin.getServer().getRegionScheduler().execute(plugin, loc, () -> {
                removeChunkTickets(session);
                if (session.getNpc() != null && session.getNpc().isSpawned()) {
                    session.getNpc().destroy();
                }
            });
        }

        if (updateDb) saveStateAsync(uuid, false, null, session.getTimeLeftSeconds());
    }

    public void addChunkTickets(ChunkloadSession session) {
        World world = session.getWorld();
        if (world == null) return;
        int cx = session.getCenterChunkX();
        int cz = session.getCenterChunkZ();
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                world.addPluginChunkTicket(cx + dx, cz + dz, plugin);
            }
        }
        session.setTicketsActive(true);
    }

    public void removeChunkTickets(ChunkloadSession session) {
        World world = session.getWorld();
        if (world == null) return;
        int cx = session.getCenterChunkX();
        int cz = session.getCenterChunkZ();
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                world.removePluginChunkTicket(cx + dx, cz + dz, plugin);
            }
        }
        session.setTicketsActive(false);
    }

    private void updateResetData(UUID uuid, int timeLeft, long lastReset) {
        String query = "INSERT INTO user_profiles (uuid, chunkload_time_left, chunkload_last_reset) VALUES (?, ?, ?) " +
                "ON CONFLICT(uuid) DO UPDATE SET chunkload_time_left = ?, chunkload_last_reset = ?";
        try (Connection conn = plugin.getDatabaseManager().getConnection();
             PreparedStatement ps = conn.prepareStatement(query)) {
            ps.setString(1, uuid.toString());
            ps.setInt(2, timeLeft);
            ps.setLong(3, lastReset);
            ps.setInt(4, timeLeft);
            ps.setLong(5, lastReset);
            ps.executeUpdate();
        } catch (SQLException e) {
            plugin.getLogger().warning("Ошибка БД в ChunkloadModule: " + e.getMessage());
        }
    }

    private void saveStateAsync(UUID uuid, boolean isActive, Location loc, int timeLeft) {
        plugin.getServer().getAsyncScheduler().runNow(plugin, task -> {
            String query = "INSERT INTO user_profiles (uuid, chunkload_time_left, chunkload_is_active, chunkload_world, chunkload_x, chunkload_y, chunkload_z) " +
                    "VALUES (?, ?, ?, ?, ?, ?, ?) " +
                    "ON CONFLICT(uuid) DO UPDATE SET chunkload_time_left = ?, chunkload_is_active = ?, chunkload_world = ?, chunkload_x = ?, chunkload_y = ?, chunkload_z = ?";
            try (Connection conn = plugin.getDatabaseManager().getConnection();
                 PreparedStatement ps = conn.prepareStatement(query)) {
                ps.setString(1, uuid.toString());
                ps.setInt(2, timeLeft);
                ps.setBoolean(3, isActive);

                if (loc != null && loc.getWorld() != null) {
                    ps.setString(4, loc.getWorld().getName());
                    ps.setDouble(5, loc.getX());
                    ps.setDouble(6, loc.getY());
                    ps.setDouble(7, loc.getZ());
                    ps.setString(10, loc.getWorld().getName());
                    ps.setDouble(11, loc.getX());
                    ps.setDouble(12, loc.getY());
                    ps.setDouble(13, loc.getZ());
                } else {
                    ps.setNull(4, java.sql.Types.VARCHAR);
                    ps.setNull(5, java.sql.Types.DOUBLE);
                    ps.setNull(6, java.sql.Types.DOUBLE);
                    ps.setNull(7, java.sql.Types.DOUBLE);
                    ps.setNull(10, java.sql.Types.VARCHAR);
                    ps.setNull(11, java.sql.Types.DOUBLE);
                    ps.setNull(12, java.sql.Types.DOUBLE);
                    ps.setNull(13, java.sql.Types.DOUBLE);
                }
                ps.setInt(8, timeLeft);
                ps.setBoolean(9, isActive);
                ps.executeUpdate();
            } catch (SQLException ignored) {}
        });
    }

    private void saveTimeSync(UUID uuid, int timeLeft) {
        String query = "INSERT INTO user_profiles (uuid, chunkload_time_left) VALUES (?, ?) ON CONFLICT(uuid) DO UPDATE SET chunkload_time_left = ?";
        try (Connection conn = plugin.getDatabaseManager().getConnection();
             PreparedStatement ps = conn.prepareStatement(query)) {
            ps.setString(1, uuid.toString());
            ps.setInt(2, timeLeft);
            ps.setInt(3, timeLeft);
            ps.executeUpdate();
        } catch (SQLException ignored) {}
    }

    private String formatTime(int totalSeconds) {
        int hours = totalSeconds / 3600;
        int minutes = (totalSeconds % 3600) / 60;
        int seconds = totalSeconds % 60;
        return String.format("%02d:%02d:%02d", hours, minutes, seconds);
    }
}