package com.undyingworld.undyingfeatures.modules;

import com.undyingworld.undyingfeatures.UndyingFeatures;
import com.undyingworld.undyingfeatures.utils.MessageUtil;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.Container;
import org.bukkit.block.data.BlockData;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitTask;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public class ArchitectModule implements FeatureModule, CommandExecutor, TabCompleter, Listener {

    private final UndyingFeatures plugin;
    private final NamespacedKey wandKey;
    private final NamespacedKey oldWandKey;
    private final NamespacedKey modeKey;
    private final NamespacedKey sizeKey;

    private final Map<Integer, MenuIcon> menuCache = new ConcurrentHashMap<>();
    private final Map<UUID, Long> cooldowns = new ConcurrentHashMap<>();
    private final Map<UUID, Map<String, String>> debugPropertiesCache = new ConcurrentHashMap<>();
    private BukkitTask actionBarTask;

    private static final Map<String, String[]> ENUM_PROPERTIES = new HashMap<>();

    static {
        ENUM_PROPERTIES.put("facing", new String[]{"north", "east", "south", "west", "up", "down"});
        ENUM_PROPERTIES.put("half", new String[]{"upper", "lower", "top", "bottom"});
        ENUM_PROPERTIES.put("axis", new String[]{"x", "y", "z"});
        ENUM_PROPERTIES.put("shape", new String[]{"straight", "inner_left", "inner_right", "outer_left", "outer_right"});
        ENUM_PROPERTIES.put("type", new String[]{"single", "left", "right", "top", "bottom"});
        ENUM_PROPERTIES.put("hinge", new String[]{"left", "right"});
        ENUM_PROPERTIES.put("attachment", new String[]{"floor", "ceiling", "single_wall", "double_wall"});
        ENUM_PROPERTIES.put("face", new String[]{"floor", "wall", "ceiling"});
        ENUM_PROPERTIES.put("part", new String[]{"head", "foot"});
        ENUM_PROPERTIES.put("thickness", new String[]{"tip", "frustum", "middle", "base", "tip_merge"});
        ENUM_PROPERTIES.put("vertical_direction", new String[]{"up", "down"});
        ENUM_PROPERTIES.put("tilt", new String[]{"none", "unstable", "partial", "full"});
        ENUM_PROPERTIES.put("sculk_sensor_phase", new String[]{"inactive", "active", "cooldown"});
        ENUM_PROPERTIES.put("mode", new String[]{"compare", "subtract"});
    }

    public ArchitectModule(UndyingFeatures plugin) {
        this.plugin = plugin;
        this.wandKey = new NamespacedKey(plugin, "architect_wand");
        this.oldWandKey = new NamespacedKey(plugin, "debug_stick");
        this.modeKey = new NamespacedKey(plugin, "architect_mode");
        this.sizeKey = new NamespacedKey(plugin, "architect_size");
    }

    @Override
    public void onEnable() {
        if (plugin.getCommand("uarchitect") != null) {
            plugin.getCommand("uarchitect").setExecutor(this);
            plugin.getCommand("uarchitect").setTabCompleter(this);
        }
        Bukkit.getPluginManager().registerEvents(this, plugin);
        loadMenuCache();
        startActionBarTask();
    }

    @Override
    public void onDisable() {
        if (actionBarTask != null) {
            actionBarTask.cancel();
            actionBarTask = null;
        }
        menuCache.clear();
        cooldowns.clear();
        debugPropertiesCache.clear();
    }

    @Override
    public String getModuleName() {
        return "ArchitectModule";
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        cooldowns.remove(uuid);
        debugPropertiesCache.remove(uuid);
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, String[] args) {
        if (!(sender instanceof Player player)) return true;
        if (!player.hasPermission("undyingfeatures.architect")) {
            player.sendMessage(MessageUtil.parse("general.no_permission"));
            return true;
        }

        if (args.length == 0) {
            giveWand(player);
            return true;
        }

        if (args.length >= 2 && args[0].equalsIgnoreCase("mode")) {
            ItemStack hand = player.getInventory().getItemInMainHand();
            if (!isWand(hand)) {
                player.sendMessage(MessageUtil.parse("architect.wand_not_in_hand"));
                return true;
            }

            String modeStr = args[1].toUpperCase();
            try {
                Mode newMode = Mode.valueOf(modeStr);
                ArchitectData data = readData(hand);
                data.mode = newMode;
                boolean sizeNotSupported = false;

                if (args.length == 3) {
                    if (newMode == Mode.DEBUG || newMode == Mode.REPLACER) {
                        sizeNotSupported = true;
                    } else {
                        try {
                            int parsedSize = Integer.parseInt(args[2]);
                            if (newMode == Mode.SURFACE) {
                                data.size = Math.max(3, Math.min(5, parsedSize));
                            } else {
                                int maxSize = newMode == Mode.LINE ? plugin.getConfigManager().getConfig("config.yml").getInt("modules.architect.max-line-length", 32) : plugin.getConfigManager().getConfig("config.yml").getInt("modules.architect.max-pillar-height", 32);
                                data.size = Math.max(1, Math.min(maxSize, parsedSize));
                            }
                        } catch (NumberFormatException ignored) {}
                    }
                } else {
                    if (newMode == Mode.SURFACE) {
                        if (data.size < 3 || data.size > 5) data.size = 3;
                    }
                }

                writeData(hand, data);

                String msg = MessageUtil.getRawString("architect.mode_changed").replace("%mode%", newMode.name());
                player.sendMessage(MessageUtil.parseRaw(msg));

                if (sizeNotSupported) {
                    player.sendMessage(MessageUtil.parse("architect.size_not_supported"));
                }

                player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 1.0f, 1.0f);
            } catch (IllegalArgumentException e) {
                player.sendMessage(MessageUtil.parse("architect.unknown_mode"));
            }
        }
        return true;
    }

    @Override
    public @Nullable List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command, @NotNull String alias, @NotNull String[] args) {
        List<String> completions = new ArrayList<>();
        if (args.length == 1) {
            completions.add("mode");
        } else if (args.length == 2 && args[0].equalsIgnoreCase("mode")) {
            for (Mode m : Mode.values()) completions.add(m.name().toLowerCase());
        } else if (args.length == 3 && args[0].equalsIgnoreCase("mode")) {
            try {
                Mode m = Mode.valueOf(args[1].toUpperCase());
                if (m == Mode.LINE || m == Mode.PILLAR) {
                    completions.addAll(Arrays.asList("1", "5", "10", "16"));
                } else if (m == Mode.SURFACE) {
                    completions.addAll(Arrays.asList("3", "4", "5"));
                }
            } catch (IllegalArgumentException ignored) {}
        }
        return completions;
    }

    private void giveWand(Player player) {
        FileConfiguration config = plugin.getConfigManager().getConfig("config.yml");
        Material mat = Material.matchMaterial(config.getString("modules.architect.item.material", "DEBUG_STICK"));
        if (mat == null) mat = Material.DEBUG_STICK;

        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(MessageUtil.parseRaw(config.getString("modules.architect.item.name", "<gradient:#00ff88:#00aaff>Жезл Архитектора</gradient>")));
            List<Component> lore = new ArrayList<>();
            for (String line : config.getStringList("modules.architect.item.lore")) {
                lore.add(MessageUtil.parseRaw(line));
            }
            meta.lore(lore);

            meta.getPersistentDataContainer().set(wandKey, PersistentDataType.BYTE, (byte) 1);
            meta.getPersistentDataContainer().set(modeKey, PersistentDataType.STRING, Mode.DEBUG.name());
            meta.getPersistentDataContainer().set(sizeKey, PersistentDataType.INTEGER, 1);
            item.setItemMeta(meta);
        }
        player.getInventory().addItem(item).forEach((k, v) -> player.getWorld().dropItemNaturally(player.getLocation(), v));
        player.sendMessage(MessageUtil.parse("architect.given"));
    }

    private boolean isWand(ItemStack item) {
        if (item == null || item.getType().isAir() || !item.hasItemMeta()) return false;
        return item.getItemMeta().getPersistentDataContainer().has(wandKey, PersistentDataType.BYTE) ||
                item.getItemMeta().getPersistentDataContainer().has(oldWandKey, PersistentDataType.BYTE);
    }

    private ArchitectData readData(ItemStack item) {
        if (item == null || !item.hasItemMeta()) return new ArchitectData(Mode.DEBUG, 1);
        ItemMeta meta = item.getItemMeta();
        String modeStr = meta.getPersistentDataContainer().getOrDefault(modeKey, PersistentDataType.STRING, Mode.DEBUG.name());
        int size = meta.getPersistentDataContainer().getOrDefault(sizeKey, PersistentDataType.INTEGER, 1);

        Mode mode = Mode.DEBUG;
        try {
            mode = Mode.valueOf(modeStr);
        } catch (IllegalArgumentException ignored) {}

        return new ArchitectData(mode, size);
    }

    private void writeData(ItemStack item, ArchitectData data) {
        if (item == null || !item.hasItemMeta()) return;
        ItemMeta meta = item.getItemMeta();
        meta.getPersistentDataContainer().set(modeKey, PersistentDataType.STRING, data.mode.name());
        meta.getPersistentDataContainer().set(sizeKey, PersistentDataType.INTEGER, data.size);
        item.setItemMeta(meta);
    }

    private void loadMenuCache() {
        menuCache.clear();
        FileConfiguration config = plugin.getConfigManager().getConfig("menus.yml");
        ConfigurationSection items = config.getConfigurationSection("architect_menu.items");
        if (items != null) {
            for (String key : items.getKeys(false)) {
                String path = "architect_menu.items." + key;
                int slot = config.getInt(path + ".slot");
                String mode = config.getString(path + ".mode", "CLOSE");
                menuCache.put(slot, new MenuIcon(mode));
            }
        }
    }

    private void openMenu(Player player, ArchitectData data) {
        FileConfiguration config = plugin.getConfigManager().getConfig("menus.yml");
        int size = config.getInt("architect_menu.size", 27);
        Inventory inv = Bukkit.createInventory(new ArchitectMenuHolder(), size, MessageUtil.parseRaw(config.getString("architect_menu.title", "Архитектор")));

        if (config.getBoolean("architect_menu.filler.enabled")) {
            Material fillerMat = Material.matchMaterial(config.getString("architect_menu.filler.material", "BLACK_STAINED_GLASS_PANE"));
            if (fillerMat != null) {
                ItemStack filler = new ItemStack(fillerMat);
                ItemMeta meta = filler.getItemMeta();
                if (meta != null) {
                    meta.displayName(Component.empty());
                    filler.setItemMeta(meta);
                }
                for (int i = 0; i < size; i++) inv.setItem(i, filler);
            }
        }

        ConfigurationSection items = config.getConfigurationSection("architect_menu.items");
        if (items != null) {
            for (String key : items.getKeys(false)) {
                String path = "architect_menu.items." + key;
                int slot = config.getInt(path + ".slot");
                Material mat = Material.matchMaterial(config.getString(path + ".material", "STONE"));
                ItemStack item = new ItemStack(mat != null ? mat : Material.STONE);
                ItemMeta meta = item.getItemMeta();
                if (meta != null) {
                    meta.displayName(MessageUtil.parseRaw(config.getString(path + ".name", "")));
                    List<Component> lore = new ArrayList<>();
                    for (String line : config.getStringList(path + ".lore")) {
                        lore.add(MessageUtil.parseRaw(line.replace("%size%", String.valueOf(data.size))));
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
        if (!(event.getInventory().getHolder() instanceof ArchitectMenuHolder)) return;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) return;

        MenuIcon icon = menuCache.get(event.getRawSlot());
        if (icon == null) return;

        if (icon.mode.equalsIgnoreCase("CLOSE")) {
            player.closeInventory();
            return;
        }

        ItemStack hand = player.getInventory().getItemInMainHand();
        if (!isWand(hand)) {
            player.sendMessage(MessageUtil.parse("architect.wand_not_in_hand"));
            player.closeInventory();
            return;
        }

        try {
            Mode newMode = Mode.valueOf(icon.mode);
            ArchitectData data = readData(hand);

            if (event.isRightClick() && (newMode == Mode.LINE || newMode == Mode.PILLAR || newMode == Mode.SURFACE)) {
                int maxSize = 32;
                int minSize = 1;

                if (newMode == Mode.SURFACE) {
                    maxSize = 5;
                    minSize = 3;
                    data.size += 1;
                } else {
                    maxSize = newMode == Mode.LINE ?
                            plugin.getConfigManager().getConfig("config.yml").getInt("modules.architect.max-line-length", 32) :
                            plugin.getConfigManager().getConfig("config.yml").getInt("modules.architect.max-pillar-height", 32);
                    data.size += event.isShiftClick() ? 5 : 1;
                }

                if (data.size > maxSize) data.size = minSize;

                writeData(hand, data);
                player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 1.0f, 1.5f);
                openMenu(player, data);
                return;
            }

            data.mode = newMode;
            if (newMode == Mode.SURFACE) {
                if (data.size < 3 || data.size > 5) data.size = 3;
            }
            writeData(hand, data);

            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 1.0f, 1.0f);
            String msg = MessageUtil.getRawString("architect.mode_changed").replace("%mode%", newMode.name());
            player.sendMessage(MessageUtil.parseRaw(msg));
            player.closeInventory();
            updateActionBar(player, data);
        } catch (Exception ignored) {
        }
    }

    private void startActionBarTask() {
        actionBarTask = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            for (Player player : Bukkit.getOnlinePlayers()) {
                ItemStack hand = player.getInventory().getItemInMainHand();
                if (isWand(hand) && player.hasPermission("undyingfeatures.architect")) {
                    updateActionBar(player, readData(hand));
                }
            }
        }, 0L, 20L);
    }

    @EventHandler
    public void onItemHeld(PlayerItemHeldEvent event) {
        if (event.isCancelled()) return;
        Player player = event.getPlayer();
        ItemStack item = player.getInventory().getItem(event.getNewSlot());
        if (isWand(item) && player.hasPermission("undyingfeatures.architect")) {
            updateActionBar(player, readData(item));
        }
    }

    private void updateActionBar(Player player, ArchitectData data) {
        if (data == null) return;

        if (data.mode == Mode.DEBUG || data.mode == Mode.REPLACER) {
            String rawMsg = MessageUtil.getRawString("architect.actionbar_mode_no_size");
            if (rawMsg == null || rawMsg.isEmpty() || rawMsg.equals("architect.actionbar_mode_no_size")) {
                rawMsg = "<gradient:#e6b981:#e8d1a7>❖ Архитектор ❖</gradient> <dark_gray>| <white>Режим: <gradient:#ffaa00:#ff5555>%mode%</gradient>";
            }
            rawMsg = rawMsg.replace("%mode%", data.mode.name());
            player.sendActionBar(MessageUtil.parseRaw(rawMsg));
            return;
        }

        String rawMsg = MessageUtil.getRawString("architect.actionbar_mode");
        if (rawMsg == null || rawMsg.isEmpty() || rawMsg.equals("architect.actionbar_mode")) {
            rawMsg = "<gradient:#e6b981:#e8d1a7>❖ Архитектор ❖</gradient> <dark_gray>| <white>Режим: <gradient:#ffaa00:#ff5555>%mode%</gradient> <dark_gray>| <white>Размер: <gradient:#ffff55:#aaff00>%size%</gradient>";
        }
        rawMsg = rawMsg.replace("%mode%", data.mode.name()).replace("%size%", String.valueOf(data.size));
        player.sendActionBar(MessageUtil.parseRaw(rawMsg));
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPlayerInteract(PlayerInteractEvent event) {
        if (event.isCancelled() && event.getAction() != Action.RIGHT_CLICK_AIR && event.getAction() != Action.LEFT_CLICK_AIR) return;

        ItemStack item = event.getItem();
        if (!isWand(item)) return;

        event.setCancelled(true);

        Player player = event.getPlayer();
        Action action = event.getAction();

        if (event.getHand() != EquipmentSlot.HAND) return;

        if (!player.hasPermission("undyingfeatures.architect")) {
            player.sendMessage(MessageUtil.parse("general.no_permission"));
            return;
        }

        ArchitectData data = readData(item);

        if (player.isSneaking() && (action.isRightClick() || action.isLeftClick())) {
            openMenu(player, data);
            return;
        }

        Block block = event.getClickedBlock();
        if (block == null) return;

        long now = System.currentTimeMillis();
        long cooldownMs = plugin.getConfigManager().getConfig("config.yml").getLong("modules.architect.cooldown-ms", 200);
        if (now - cooldowns.getOrDefault(player.getUniqueId(), 0L) < cooldownMs) {
            player.sendActionBar(MessageUtil.parseRaw(MessageUtil.getRawString("architect.cooldown")));
            return;
        }
        cooldowns.put(player.getUniqueId(), now);

        if (isBlacklistedType(block.getType())) {
            player.sendMessage(MessageUtil.parse("architect.blacklisted_material"));
            return;
        }

        if (data.mode == Mode.DEBUG) {
            handleDebug(player, block, action);
        } else if (action == Action.RIGHT_CLICK_BLOCK) {
            BlockFace face = event.getBlockFace();
            switch (data.mode) {
                case LINE -> handleLine(player, block, face, data.size);
                case SURFACE -> handleSurface(player, block, face, data.size);
                case PILLAR -> handlePillar(player, block, face, data.size);
                case REPLACER -> handleReplacer(player, block);
            }
        }
    }

    private void handleLine(Player player, Block startBlock, BlockFace clickFace, int length) {
        ItemStack offhand = player.getInventory().getItemInOffHand();
        if (offhand.isEmpty() || !offhand.getType().isBlock()) {
            player.sendMessage(MessageUtil.parse("architect.offhand_invalid"));
            return;
        }

        BlockFace direction = player.getFacing();
        List<Block> targets = new ArrayList<>();
        Block current = startBlock.getRelative(clickFace);

        for (int i = 0; i < length; i++) {
            if (!current.getType().isAir() && !current.isReplaceable()) break;
            targets.add(current);
            current = current.getRelative(direction);
        }
        buildBlocks(player, targets, offhand.getType());
    }

    private void handleSurface(Player player, Block centerBlock, BlockFace face, int size) {
        ItemStack offhand = player.getInventory().getItemInOffHand();
        if (offhand.isEmpty() || !offhand.getType().isBlock()) {
            player.sendMessage(MessageUtil.parse("architect.offhand_invalid"));
            return;
        }

        List<Block> targets = new ArrayList<>();
        Block targetCenter = centerBlock.getRelative(face);

        int neg = -(size / 2);
        int pos = (size - 1) / 2;
        int minX = 0, maxX = 0, minY = 0, maxY = 0, minZ = 0, maxZ = 0;

        switch (face) {
            case UP, DOWN -> { minX = neg; maxX = pos; minZ = neg; maxZ = pos; }
            case NORTH, SOUTH -> { minX = neg; maxX = pos; minY = neg; maxY = pos; }
            case EAST, WEST -> { minZ = neg; maxZ = pos; minY = neg; maxY = pos; }
        }

        for (int x = minX; x <= maxX; x++) {
            for (int y = minY; y <= maxY; y++) {
                for (int z = minZ; z <= maxZ; z++) {
                    Block b = targetCenter.getRelative(x, y, z);
                    if (b.getType().isAir() || b.isReplaceable()) {
                        targets.add(b);
                    }
                }
            }
        }
        buildBlocks(player, targets, offhand.getType());
    }

    private void handlePillar(Player player, Block startBlock, BlockFace clickFace, int height) {
        ItemStack offhand = player.getInventory().getItemInOffHand();
        if (offhand.isEmpty() || !offhand.getType().isBlock()) {
            player.sendMessage(MessageUtil.parse("architect.offhand_invalid"));
            return;
        }

        BlockFace direction = (clickFace == BlockFace.DOWN) ? BlockFace.DOWN : BlockFace.UP;
        List<Block> targets = new ArrayList<>();
        Block current = startBlock.getRelative(clickFace);

        for (int i = 0; i < height; i++) {
            if (!current.getType().isAir() && !current.isReplaceable()) break;
            targets.add(current);
            current = current.getRelative(direction);
        }
        buildBlocks(player, targets, offhand.getType());
    }

    private void handleReplacer(Player player, Block startBlock) {
        ItemStack offhand = player.getInventory().getItemInOffHand();
        Material replaceType = offhand.getType();

        if (offhand.isEmpty() || !replaceType.isBlock()) {
            player.sendMessage(MessageUtil.parse("architect.offhand_invalid"));
            return;
        }

        Material targetType = startBlock.getType();
        if (targetType == replaceType) return;

        if (isBlacklistedType(replaceType)) {
            player.sendMessage(MessageUtil.parse("architect.blacklisted_material"));
            return;
        }

        if (isReplacerBlacklisted(targetType)) {
            player.sendMessage(MessageUtil.parse("architect.blacklisted_replacer"));
            return;
        }

        BlockData replaceData;
        try {
            replaceData = Bukkit.createBlockData(replaceType);
        } catch (IllegalArgumentException e) {
            player.sendMessage(MessageUtil.parse("architect.offhand_invalid"));
            return;
        }

        Set<Block> visited = new HashSet<>();
        Queue<Block> queue = new LinkedList<>();
        List<Block> toReplace = new ArrayList<>();

        queue.add(startBlock);
        visited.add(startBlock);

        while (!queue.isEmpty() && toReplace.size() < 16) {
            Block b = queue.poll();
            toReplace.add(b);

            for (BlockFace face : new BlockFace[]{BlockFace.UP, BlockFace.DOWN, BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST}) {
                Block adj = b.getRelative(face);
                if (adj.getType() == targetType && !visited.contains(adj)) {
                    visited.add(adj);
                    queue.add(adj);
                }
            }
        }

        boolean isCreative = player.getGameMode() == GameMode.CREATIVE;
        int replacements = 0;

        for (Block b : toReplace) {
            if (!isCreative && countItems(player.getInventory(), replaceType) <= 0) {
                player.sendMessage(MessageUtil.parse("architect.insufficient_blocks"));
                break;
            }

            if (!canBreak(player, b) || !canBuild(player, b, replaceType)) {
                player.sendMessage(MessageUtil.parse("architect.wg_deny"));
                break;
            }

            Material oldMat = b.getType();
            BlockData oldData = b.getBlockData();

            CPHook.logRemoval(player, b, oldMat, oldData);
            b.setBlockData(replaceData, false);
            CPHook.logPlacement(player, b, replaceType, replaceData);

            if (!isCreative) {
                removeItems(player.getInventory(), replaceType, 1);
                giveItem(player, new ItemStack(targetType, 1));
            }
            replacements++;
        }

        if (replacements > 0) {
            player.playSound(player.getLocation(), Sound.BLOCK_STONE_PLACE, 1.0f, 1.0f);
        }
    }

    private void handleDebug(Player player, Block block, Action action) {
        if (action != Action.LEFT_CLICK_BLOCK && action != Action.RIGHT_CLICK_BLOCK) return;
        if (!canBuild(player, block, block.getType())) {
            player.sendMessage(MessageUtil.parse("architect.wg_deny"));
            return;
        }

        FileConfiguration config = plugin.getConfigManager().getConfig("config.yml");
        List<String> blacklistedProperties = config.getStringList("modules.architect.blacklisted-properties");
        List<String> lowerBlacklist = blacklistedProperties.stream().map(String::toLowerCase).toList();

        BlockData currentData = block.getBlockData();
        List<String> availableProps = getAvailableProperties(currentData, lowerBlacklist);

        if (availableProps.isEmpty()) {
            player.sendActionBar(Component.text("Нет свойств для отладки."));
            return;
        }

        Map<String, String> playerCache = debugPropertiesCache.computeIfAbsent(player.getUniqueId(), k -> new LinkedHashMap<String, String>(16, 0.75f, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<String, String> eldest) {
                return size() > 50;
            }
        });

        String posKey = block.getWorld().getName() + ":" + block.getX() + ":" + block.getY() + ":" + block.getZ();
        String currentProp = playerCache.get(posKey);

        if (action == Action.LEFT_CLICK_BLOCK) {
            int nextIndex = 0;
            if (currentProp != null && availableProps.contains(currentProp)) {
                nextIndex = (availableProps.indexOf(currentProp) + 1) % availableProps.size();
            }
            String selectedProp = availableProps.get(nextIndex);
            playerCache.put(posKey, selectedProp);

            String val = getPropertyValueString(currentData, selectedProp);
            String rawMsg = MessageUtil.getRawString("architect.actionbar_debug_prop")
                    .replace("%property%", selectedProp)
                    .replace("%value%", val);

            player.sendActionBar(MessageUtil.parseRaw(rawMsg));
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.4f, 1.6f);

        } else {
            if (currentProp == null || !availableProps.contains(currentProp)) {
                currentProp = availableProps.get(0);
                playerCache.put(posKey, currentProp);
            }

            BlockData updatedData = cycleValue(currentData, currentProp);
            block.setBlockData(updatedData, true);

            CPHook.logPlacement(player, block, block.getType(), updatedData);

            String newVal = getPropertyValueString(updatedData, currentProp);
            String rawMsg = MessageUtil.getRawString("architect.actionbar_debug_val")
                    .replace("%property%", currentProp)
                    .replace("%value%", newVal);

            player.sendActionBar(MessageUtil.parseRaw(rawMsg));
            player.playSound(player.getLocation(), Sound.BLOCK_DISPENSER_DISPENSE, 0.4f, 1.8f);
        }
    }

    private void buildBlocks(Player player, List<Block> targets, Material material) {
        if (hasGravity(material)) return;

        if (isBlacklistedType(material)) {
            player.sendMessage(MessageUtil.parse("architect.blacklisted_material"));
            return;
        }

        BlockData data;
        try {
            data = Bukkit.createBlockData(material);
        } catch (IllegalArgumentException e) {
            player.sendMessage(MessageUtil.parse("architect.offhand_invalid"));
            return;
        }

        boolean isCreative = player.getGameMode() == GameMode.CREATIVE;
        int placed = 0;

        for (Block b : targets) {
            if (!isCreative && countItems(player.getInventory(), material) <= 0) {
                player.sendMessage(MessageUtil.parse("architect.insufficient_blocks"));
                break;
            }
            if (b.getBoundingBox().overlaps(player.getBoundingBox())) {
                player.sendMessage(MessageUtil.parse("architect.player_inside"));
                continue;
            }
            if (!canBuild(player, b, material)) {
                player.sendMessage(MessageUtil.parse("architect.wg_deny"));
                break;
            }

            b.setBlockData(data, false);
            CPHook.logPlacement(player, b, material, data);

            if (!isCreative) {
                removeItems(player.getInventory(), material, 1);
            }
            placed++;
        }

        if (placed > 0) {
            player.playSound(player.getLocation(), Sound.BLOCK_STONE_PLACE, 1.0f, 1.0f);
        }
    }

    private boolean canBuild(Player player, Block block, Material newMaterial) {
        BlockPlaceEvent placeEvent = new BlockPlaceEvent(block, block.getState(), block, new ItemStack(newMaterial), player, true, EquipmentSlot.HAND);
        Bukkit.getPluginManager().callEvent(placeEvent);
        return !placeEvent.isCancelled();
    }

    private boolean canBreak(Player player, Block block) {
        BlockBreakEvent breakEvent = new BlockBreakEvent(block, player);
        breakEvent.setDropItems(false);
        Bukkit.getPluginManager().callEvent(breakEvent);
        return !breakEvent.isCancelled();
    }

    private List<String> getAvailableProperties(BlockData blockData, List<String> blacklist) {
        List<String> result = new ArrayList<>();
        String dataStr = blockData.getAsString();
        int startIndex = dataStr.indexOf('[');
        int endIndex = dataStr.indexOf(']');
        if (startIndex != -1 && endIndex != -1) {
            String propsStr = dataStr.substring(startIndex + 1, endIndex);
            for (String prop : propsStr.split(",")) {
                String[] parts = prop.split("=");
                if (parts.length == 2 && !blacklist.contains(parts[0].toLowerCase())) {
                    result.add(parts[0]);
                }
            }
        }
        return result;
    }

    private String getPropertyValueString(BlockData blockData, String propertyName) {
        String dataStr = blockData.getAsString();
        int startIndex = dataStr.indexOf('[');
        int endIndex = dataStr.indexOf(']');
        if (startIndex != -1 && endIndex != -1) {
            String propsStr = dataStr.substring(startIndex + 1, endIndex);
            for (String prop : propsStr.split(",")) {
                String[] parts = prop.split("=");
                if (parts.length == 2 && parts[0].equalsIgnoreCase(propertyName)) {
                    return parts[1];
                }
            }
        }
        return "";
    }

    private BlockData cycleValue(BlockData currentData, String propertyName) {
        String currentValue = getPropertyValueString(currentData, propertyName);
        if (currentValue.isEmpty()) return currentData;

        if (currentValue.equals("true")) return tryCreate(currentData, propertyName, "false");
        if (currentValue.equals("false")) return tryCreate(currentData, propertyName, "true");

        try {
            int val = Integer.parseInt(currentValue);
            for (int i = 1; i <= 25; i++) {
                BlockData test = tryCreate(currentData, propertyName, String.valueOf(val + i));
                if (test != null) return test;
                if (i == 1) break;
            }
            for (int i = 0; i <= 25; i++) {
                BlockData test = tryCreate(currentData, propertyName, String.valueOf(i));
                if (test != null) return test;
            }
        } catch (NumberFormatException ignored) {}

        String[] possibleValues = ENUM_PROPERTIES.get(propertyName.toLowerCase());
        if (possibleValues != null) {
            int currentIndex = -1;
            for (int i = 0; i < possibleValues.length; i++) {
                if (possibleValues[i].equalsIgnoreCase(currentValue)) {
                    currentIndex = i;
                    break;
                }
            }
            if (currentIndex != -1) {
                for (int offset = 1; offset <= possibleValues.length; offset++) {
                    int nextIndex = (currentIndex + offset) % possibleValues.length;
                    BlockData test = tryCreate(currentData, propertyName, possibleValues[nextIndex]);
                    if (test != null) return test;
                }
            }
        }
        return currentData;
    }

    private BlockData tryCreate(BlockData currentData, String prop, String val) {
        String dataStr = currentData.getAsString();
        String regex = "(?<=[,\\[])" + prop + "=[^,\\]]+";
        String replaced = dataStr.replaceFirst(regex, prop + "=" + val);
        try {
            BlockData newData = Bukkit.createBlockData(replaced);
            if (newData.getAsString().contains(prop + "=" + val)) {
                return newData;
            }
        } catch (IllegalArgumentException ignored) {}
        return null;
    }

    private boolean isBlacklistedType(Material mat) {
        if (mat == Material.BEDROCK || mat == Material.BARRIER || mat == Material.END_PORTAL || mat == Material.END_PORTAL_FRAME || mat == Material.COMMAND_BLOCK) return true;
        FileConfiguration config = plugin.getConfigManager().getConfig("config.yml");
        List<String> list = config.getStringList("modules.architect.blacklisted-materials");
        return list.stream().anyMatch(s -> s.equalsIgnoreCase(mat.name()));
    }

    private boolean isReplacerBlacklisted(Material mat) {
        FileConfiguration config = plugin.getConfigManager().getConfig("config.yml");
        List<String> list = config.getStringList("modules.architect.replacer-blacklisted-materials");
        return list.stream().anyMatch(s -> s.equalsIgnoreCase(mat.name()));
    }

    private boolean hasGravity(Material mat) {
        return mat == Material.SAND || mat == Material.GRAVEL || mat == Material.ANVIL || mat.name().contains("POWDER");
    }

    private int countItems(Inventory inv, Material mat) {
        int count = 0;
        for (ItemStack item : inv.getContents()) {
            if (item != null && item.getType() == mat) {
                count += item.getAmount();
            }
        }
        return count;
    }

    private void removeItems(Inventory inv, Material mat, int amount) {
        int remaining = amount;
        for (int i = 0; i < inv.getSize(); i++) {
            ItemStack item = inv.getItem(i);
            if (item != null && item.getType() == mat) {
                if (item.getAmount() > remaining) {
                    item.setAmount(item.getAmount() - remaining);
                    break;
                } else {
                    remaining -= item.getAmount();
                    inv.setItem(i, null);
                }
            }
        }
    }

    private void giveItem(Player player, ItemStack item) {
        player.getInventory().addItem(item).forEach((k, v) -> player.getWorld().dropItemNaturally(player.getLocation(), v));
    }

    private enum Mode {
        DEBUG, LINE, SURFACE, PILLAR, REPLACER
    }

    private static class ArchitectData {
        Mode mode;
        int size;

        ArchitectData(Mode mode, int size) {
            this.mode = mode;
            this.size = size;
        }
    }

    private record MenuIcon(String mode) {}

    public static class ArchitectMenuHolder implements InventoryHolder {
        @Override
        public @NotNull Inventory getInventory() {
            throw new UnsupportedOperationException();
        }
    }

    private static class CPHook {
        static void logPlacement(Player p, Block b, Material m, BlockData d) {
            if (Bukkit.getPluginManager().isPluginEnabled("CoreProtect")) {
                net.coreprotect.CoreProtect cp = (net.coreprotect.CoreProtect) Bukkit.getPluginManager().getPlugin("CoreProtect");
                if (cp != null && cp.getAPI().isEnabled()) cp.getAPI().logPlacement(p.getName(), b.getLocation(), m, d);
            }
        }

        static void logRemoval(Player p, Block b, Material m, BlockData d) {
            if (Bukkit.getPluginManager().isPluginEnabled("CoreProtect")) {
                net.coreprotect.CoreProtect cp = (net.coreprotect.CoreProtect) Bukkit.getPluginManager().getPlugin("CoreProtect");
                if (cp != null && cp.getAPI().isEnabled()) cp.getAPI().logRemoval(p.getName(), b.getLocation(), m, d);
            }
        }
    }
}