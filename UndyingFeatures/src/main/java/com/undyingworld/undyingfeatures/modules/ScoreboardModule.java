package com.undyingworld.undyingfeatures.modules;

import com.undyingworld.undyingfeatures.UndyingFeatures;
import com.undyingworld.undyingfeatures.utils.MessageUtil;
import io.papermc.paper.scoreboard.numbers.NumberFormat;
import io.papermc.paper.threadedregions.scheduler.ScheduledTask;
import me.clip.placeholderapi.PlaceholderAPI;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.scoreboard.Criteria;
import org.bukkit.scoreboard.DisplaySlot;
import org.bukkit.scoreboard.Objective;
import org.bukkit.scoreboard.Score;
import org.bukkit.scoreboard.Scoreboard;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class ScoreboardModule implements FeatureModule, CommandExecutor, TabCompleter, Listener {

    private static final String OBJECTIVE_NAME = "uf_balance";
    private static final MiniMessage MINI_MESSAGE = MiniMessage.miniMessage();

    private final UndyingFeatures plugin;
    private final Map<UUID, ScheduledTask> updateTasks = new ConcurrentHashMap<>();

    private boolean enabledByDefault;
    private long updateIntervalTicks;
    private String titleTemplate;
    private List<String> lineTemplates;

    public ScoreboardModule(UndyingFeatures plugin) {
        this.plugin = plugin;
    }

    @Override
    public void onEnable() {
        if (plugin.getCommand("scoreboard") != null) {
            plugin.getCommand("scoreboard").setExecutor(this);
            plugin.getCommand("scoreboard").setTabCompleter(this);
        }
        Bukkit.getPluginManager().registerEvents(this, plugin);
        loadConfigCache();

        for (Player player : Bukkit.getOnlinePlayers()) {
            initPlayer(player);
        }
    }

    @Override
    public void onDisable() {
        for (Map.Entry<UUID, ScheduledTask> entry : updateTasks.entrySet()) {
            entry.getValue().cancel();
            Player player = Bukkit.getPlayer(entry.getKey());
            if (player != null && player.isOnline()) {
                hideBoard(player);
            }
        }
        updateTasks.clear();
    }

    @Override
    public String getModuleName() {
        return "ScoreboardModule";
    }

    public void loadConfigCache() {
        var config = plugin.getConfigManager().getConfig("config.yml");
        this.enabledByDefault = config.getBoolean("modules.scoreboard.enabled-by-default", true);
        this.updateIntervalTicks = Math.max(1, config.getLong("modules.scoreboard.update-interval-ticks", 20));
        this.titleTemplate = config.getString("modules.scoreboard.title", "<gradient:#e3c88e:#f2e4c4><b>✦ Баланс ✦</b></gradient>");
        this.lineTemplates = config.getStringList("modules.scoreboard.lines");
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("Команда доступна только игрокам.");
            return true;
        }

        if (!player.hasPermission("undyingfeatures.scoreboard")) {
            player.sendMessage(MessageUtil.parse("general.no_permission"));
            return true;
        }

        if (args.length != 1 || (!args[0].equalsIgnoreCase("on") && !args[0].equalsIgnoreCase("off"))) {
            player.sendMessage(MessageUtil.parse("scoreboard.usage"));
            return true;
        }

        boolean wantsOn = args[0].equalsIgnoreCase("on");
        boolean currentlyShown = updateTasks.containsKey(player.getUniqueId());

        if (wantsOn == currentlyShown) {
            player.sendMessage(MessageUtil.parse(wantsOn ? "scoreboard.already_enabled" : "scoreboard.already_disabled"));
            return true;
        }

        savePreferenceAsync(player.getUniqueId(), wantsOn);

        if (wantsOn) {
            showBoard(player);
            player.sendMessage(MessageUtil.parse("scoreboard.enabled"));
        } else {
            stopUpdating(player.getUniqueId());
            hideBoard(player);
            player.sendMessage(MessageUtil.parse("scoreboard.disabled"));
        }

        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            List<String> options = new ArrayList<>();
            for (String option : new String[]{"on", "off"}) {
                if (option.startsWith(args[0].toLowerCase())) {
                    options.add(option);
                }
            }
            return options;
        }
        return List.of();
    }

    @EventHandler
    public void onPlayerJoin(PlayerJoinEvent event) {
        initPlayer(event.getPlayer());
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        stopUpdating(event.getPlayer().getUniqueId());
    }

    private void initPlayer(Player player) {
        UUID uuid = player.getUniqueId();

        plugin.getServer().getAsyncScheduler().runNow(plugin, task -> {
            Boolean override = null;
            String query = "SELECT scoreboard_enabled FROM user_profiles WHERE uuid = ?";

            try (Connection conn = plugin.getDatabaseManager().getConnection();
                 PreparedStatement ps = conn.prepareStatement(query)) {
                ps.setString(1, uuid.toString());
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        boolean value = rs.getBoolean("scoreboard_enabled");
                        if (!rs.wasNull()) {
                            override = value;
                        }
                    }
                }
            } catch (SQLException e) {
                plugin.getLogger().severe("Ошибка загрузки настройки скорборда для " + player.getName() + ": " + e.getMessage());
            }

            boolean shouldShow = override != null ? override : enabledByDefault;

            player.getScheduler().run(plugin, t -> {
                if (!player.isOnline() || !player.hasPermission("undyingfeatures.scoreboard")) {
                    return;
                }
                if (shouldShow) {
                    showBoard(player);
                }
            }, null);
        });
    }

    private void showBoard(Player player) {
        Scoreboard scoreboard = Bukkit.getScoreboardManager().getNewScoreboard();
        Objective objective = scoreboard.registerNewObjective(OBJECTIVE_NAME, Criteria.DUMMY, renderTemplate(player, titleTemplate));
        objective.setDisplaySlot(DisplaySlot.SIDEBAR);
        objective.numberFormat(NumberFormat.blank());

        player.setScoreboard(scoreboard);
        renderLines(player);

        stopUpdating(player.getUniqueId());
        ScheduledTask newTask = player.getScheduler().runAtFixedRate(plugin, t -> refreshBoard(player), null, updateIntervalTicks, updateIntervalTicks);
        if (newTask != null) {
            updateTasks.put(player.getUniqueId(), newTask);
        }
    }

    private void refreshBoard(Player player) {
        if (!player.isOnline() || !player.hasPermission("undyingfeatures.scoreboard")) {
            stopUpdating(player.getUniqueId());
            hideBoard(player);
            return;
        }

        Objective objective = player.getScoreboard().getObjective(OBJECTIVE_NAME);
        if (objective == null) {
            // Скорборд игрока был подменен другим источником — прекращаем обновление.
            stopUpdating(player.getUniqueId());
            return;
        }

        objective.displayName(renderTemplate(player, titleTemplate));
        renderLines(player);
    }

    private void renderLines(Player player) {
        Objective objective = player.getScoreboard().getObjective(OBJECTIVE_NAME);
        if (objective == null) return;

        int size = lineTemplates.size();
        for (int i = 0; i < size; i++) {
            Score score = objective.getScore("uf_line_" + i);
            score.customName(renderTemplate(player, lineTemplates.get(i)));
            score.setScore(size - i);
        }
    }

    private Component renderTemplate(Player player, String template) {
        if (template == null || template.isEmpty()) {
            return Component.empty();
        }

        String processed = template;
        if (Bukkit.getPluginManager().getPlugin("PlaceholderAPI") != null) {
            processed = PlaceholderAPI.setPlaceholders(player, processed);
        }

        return MINI_MESSAGE.deserialize(processed);
    }

    private void hideBoard(Player player) {
        Scoreboard current = player.getScoreboard();
        if (current.getObjective(OBJECTIVE_NAME) != null) {
            player.setScoreboard(Bukkit.getScoreboardManager().getMainScoreboard());
        }
    }

    private void stopUpdating(UUID uuid) {
        ScheduledTask task = updateTasks.remove(uuid);
        if (task != null) {
            task.cancel();
        }
    }

    private void savePreferenceAsync(UUID uuid, boolean enabled) {
        plugin.getServer().getAsyncScheduler().runNow(plugin, task -> {
            String query = "INSERT INTO user_profiles (uuid, scoreboard_enabled) VALUES (?, ?) ON CONFLICT(uuid) DO UPDATE SET scoreboard_enabled = ?";
            try (Connection conn = plugin.getDatabaseManager().getConnection();
                 PreparedStatement ps = conn.prepareStatement(query)) {
                ps.setString(1, uuid.toString());
                ps.setBoolean(2, enabled);
                ps.setBoolean(3, enabled);
                ps.executeUpdate();
            } catch (SQLException e) {
                plugin.getLogger().severe("Ошибка при сохранении настройки скорборда в БД: " + e.getMessage());
            }
        });
    }
}
