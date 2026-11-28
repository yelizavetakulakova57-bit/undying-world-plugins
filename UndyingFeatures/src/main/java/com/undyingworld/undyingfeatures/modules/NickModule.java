package com.undyingworld.undyingfeatures.modules;

import com.undyingworld.undyingfeatures.UndyingFeatures;
import com.undyingworld.undyingfeatures.utils.MessageUtil;
import me.clip.placeholderapi.PlaceholderAPI;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.jetbrains.annotations.NotNull;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class NickModule implements FeatureModule, CommandExecutor, Listener {

    private static NickModule instance;
    private final UndyingFeatures plugin;
    private final Map<UUID, String> activeNicks = new ConcurrentHashMap<>();
    private final Map<Integer, NickMenuItem> menuCache = new ConcurrentHashMap<>();
    private UndyingFeaturesExpansion expansion;

    public NickModule(UndyingFeatures plugin) {
        this.plugin = plugin;
    }

    @Override
    public void onEnable() {
        instance = this;
        if (plugin.getCommand("unick") != null) {
            plugin.getCommand("unick").setExecutor(this);
        }
        Bukkit.getPluginManager().registerEvents(this, plugin);

        if (Bukkit.getPluginManager().getPlugin("PlaceholderAPI") != null) {
            expansion = new UndyingFeaturesExpansion(this);
            expansion.register();
        }
        loadMenuCache();

        for (Player player : Bukkit.getOnlinePlayers()) {
            restoreOnlinePlayer(player);
        }
    }

    @Override
    public void onDisable() {
        if (expansion != null) {
            expansion.unregister();
            expansion = null;
        }
        activeNicks.clear();
        menuCache.clear();
        instance = null;
    }

    @Override
    public String getModuleName() {
        return "NickModule";
    }

    public static NickModule getInstance() {
        return instance;
    }

    public String getActiveNickFormat(UUID uuid) {
        return activeNicks.get(uuid);
    }

    public String getPlayerCustomNick(Player player) {
        if (player == null || !player.hasPermission("undyingfeatures.unick")) {
            return null;
        }
        String format = activeNicks.get(player.getUniqueId());
        if (format == null || format.isEmpty() || format.equalsIgnoreCase("reset")) {
            return null;
        }
        return format.replace("%player%", player.getName());
    }

    public void loadMenuCache() {
        menuCache.clear();
        FileConfiguration config = plugin.getConfigManager().getConfig("menus.yml");
        ConfigurationSection items = config.getConfigurationSection("unick_menu.items");
        if (items == null) return;

        for (String key : items.getKeys(false)) {
            String path = "unick_menu.items." + key;
            int slot = config.getInt(path + ".slot");
            String format = config.getString(path + ".format", "");
            menuCache.put(slot, new NickMenuItem(format));
        }
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, String[] args) {
        if (!(sender instanceof Player player)) return true;
        if (!player.hasPermission("undyingfeatures.unick")) {
            player.sendMessage(MessageUtil.parse("general.no_permission"));
            return true;
        }
        openNickMenu(player);
        return true;
    }

    private void openNickMenu(Player player) {
        FileConfiguration config = plugin.getConfigManager().getConfig("menus.yml");
        int size = config.getInt("unick_menu.size", 54);
        Component title = MessageUtil.parseRaw(config.getString("unick_menu.title", "Меню"));
        Inventory inv = Bukkit.createInventory(new NickMenuHolder(), size, title);

        ConfigurationSection filler = config.getConfigurationSection("unick_menu.filler");
        if (filler != null && filler.getBoolean("enabled", false)) {
            Material fillerMat = Material.matchMaterial(filler.getString("material", "GRAY_STAINED_GLASS_PANE"));
            if (fillerMat == null) fillerMat = Material.GRAY_STAINED_GLASS_PANE;

            ItemStack fillerItem = new ItemStack(fillerMat);
            ItemMeta fillerMeta = fillerItem.getItemMeta();
            if (fillerMeta != null) {
                fillerMeta.displayName(MessageUtil.parseRaw(filler.getString("name", " ")));
                fillerItem.setItemMeta(fillerMeta);
            }

            for (int i = 0; i < size; i++) {
                inv.setItem(i, fillerItem);
            }
        }

        ConfigurationSection items = config.getConfigurationSection("unick_menu.items");
        if (items != null) {
            boolean hasPAPI = Bukkit.getPluginManager().getPlugin("PlaceholderAPI") != null;

            for (String key : items.getKeys(false)) {
                String path = "unick_menu.items." + key;
                int slot = config.getInt(path + ".slot");
                Material mat = Material.matchMaterial(config.getString(path + ".material", "STONE"));
                if (mat == null) mat = Material.STONE;

                ItemStack item = new ItemStack(mat);
                ItemMeta meta = item.getItemMeta();
                if (meta != null) {
                    meta.displayName(MessageUtil.parseRaw(config.getString(path + ".name", "")));

                    List<String> loreStr = config.getStringList(path + ".lore");
                    List<Component> lore = new ArrayList<>();

                    for (String l : loreStr) {
                        String processedLine = l.replace("%player%", player.getName());
                        if (hasPAPI) {
                            processedLine = PlaceholderAPI.setPlaceholders(player, processedLine);
                        } else {
                            processedLine = processedLine.replace("%undyingfeatures_nick%", player.getName());
                        }
                        lore.add(MessageUtil.parseRaw(processedLine));
                    }

                    meta.lore(lore);
                    item.setItemMeta(meta);
                }
                inv.setItem(slot, item);
            }
        }

        player.openInventory(inv);
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        if (event.isCancelled()) return;
        if (!(event.getInventory().getHolder() instanceof NickMenuHolder)) return;
        event.setCancelled(true);
        if (event.getCurrentItem() == null) return;
        if (!(event.getWhoClicked() instanceof Player player)) return;

        NickMenuItem itemData = menuCache.get(event.getRawSlot());
        if (itemData == null) return;

        String format = itemData.format();
        if (format.equalsIgnoreCase("close")) {
            player.closeInventory();
            return;
        }

        if (format.equalsIgnoreCase("reset")) {
            activeNicks.remove(player.getUniqueId());
            updateDatabaseAsync(player.getUniqueId(), null);
            player.playerListName(null);
            player.sendMessage(MessageUtil.parse("nick.reset"));
        } else {
            activeNicks.put(player.getUniqueId(), format);
            updateDatabaseAsync(player.getUniqueId(), format);

            String parsed = format.replace("%player%", player.getName());
            player.playerListName(MiniMessage.miniMessage().deserialize(parsed));

            player.sendMessage(MessageUtil.parse("nick.success"));
        }
        player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1.0f, 2.0f);
        player.closeInventory();
    }

    @EventHandler
    public void onPlayerPreLogin(AsyncPlayerPreLoginEvent event) {
        UUID uuid = event.getUniqueId();
        String query = "SELECT active_nick FROM user_profiles WHERE uuid = ?";
        try (Connection conn = plugin.getDatabaseManager().getConnection();
             PreparedStatement ps = conn.prepareStatement(query)) {
            ps.setString(1, uuid.toString());
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    String nick = rs.getString("active_nick");
                    if (nick != null && !nick.isEmpty()) {
                        activeNicks.put(uuid, nick);
                    }
                }
            }
        } catch (SQLException e) {
            plugin.getLogger().severe("Ошибка при загрузке active_nick: " + e.getMessage());
        }
    }

    @EventHandler
    public void onPlayerJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        String nick = activeNicks.get(player.getUniqueId());
        boolean revoked = false;

        if (nick != null && !nick.isEmpty()) {
            if (!player.hasPermission("undyingfeatures.unick") || !isFormatRegistered(nick)) {
                activeNicks.remove(player.getUniqueId());
                updateDatabaseAsync(player.getUniqueId(), null);
                revoked = true;
                nick = null;
            }
        }

        final String finalNick = nick;
        final boolean finalRevoked = revoked;

        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (player.isOnline()) {
                if (finalNick != null && !finalNick.equalsIgnoreCase("reset")) {
                    String parsed = finalNick.replace("%player%", player.getName());
                    player.playerListName(MiniMessage.miniMessage().deserialize(parsed));
                }
                if (finalRevoked) {
                    player.sendMessage(MessageUtil.parse("nick.revoked"));
                }
            }
        }, 3L);
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        activeNicks.remove(event.getPlayer().getUniqueId());
    }

    private boolean isFormatRegistered(String format) {
        for (NickMenuItem item : menuCache.values()) {
            if (item.format().equals(format)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Восстанавливает активный ник уже подключенного игрока из БД.
     * Нужно при /uf reload: ModuleManager пересоздает NickModule с пустым activeNicks,
     * а PlayerJoinEvent/AsyncPlayerPreLoginEvent для уже онлайн-игроков повторно не срабатывают.
     */
    private void restoreOnlinePlayer(Player player) {
        UUID uuid = player.getUniqueId();

        plugin.getServer().getAsyncScheduler().runNow(plugin, task -> {
            String nick = null;
            String query = "SELECT active_nick FROM user_profiles WHERE uuid = ?";

            try (Connection conn = plugin.getDatabaseManager().getConnection();
                 PreparedStatement ps = conn.prepareStatement(query)) {
                ps.setString(1, uuid.toString());
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        nick = rs.getString("active_nick");
                    }
                }
            } catch (SQLException e) {
                plugin.getLogger().severe("Ошибка при восстановлении active_nick для " + player.getName() + ": " + e.getMessage());
                return;
            }

            if (nick == null || nick.isEmpty()) {
                return;
            }

            boolean revoked = !player.hasPermission("undyingfeatures.unick") || !isFormatRegistered(nick);
            String finalNick = nick;

            player.getScheduler().run(plugin, t -> {
                if (!player.isOnline()) return;

                if (revoked) {
                    activeNicks.remove(uuid);
                    updateDatabaseAsync(uuid, null);
                    player.playerListName(null);
                    player.sendMessage(MessageUtil.parse("nick.revoked"));
                } else {
                    activeNicks.put(uuid, finalNick);
                    String parsed = finalNick.replace("%player%", player.getName());
                    player.playerListName(MiniMessage.miniMessage().deserialize(parsed));
                }
            }, null);
        });
    }

    private void updateDatabaseAsync(UUID uuid, String format) {
        plugin.getServer().getAsyncScheduler().runNow(plugin, task -> {
            String query;
            if (format == null) {
                query = "UPDATE user_profiles SET active_nick = NULL WHERE uuid = ?";
            } else {
                query = "INSERT INTO user_profiles (uuid, active_nick) VALUES (?, ?) ON CONFLICT(uuid) DO UPDATE SET active_nick = ?";
            }

            try (Connection conn = plugin.getDatabaseManager().getConnection();
                 PreparedStatement ps = conn.prepareStatement(query)) {

                ps.setString(1, uuid.toString());
                if (format != null) {
                    ps.setString(2, format);
                    ps.setString(3, format);
                }

                ps.executeUpdate();
            } catch (SQLException e) {
                plugin.getLogger().severe("Ошибка сохранения active_nick в БД: " + e.getMessage());
            }
        });
    }

    public static class NickMenuHolder implements InventoryHolder {
        @Override
        public @NotNull Inventory getInventory() {
            throw new UnsupportedOperationException("NickMenuHolder является маркером");
        }
    }

    private record NickMenuItem(String format) {}
}