package ru.undying.inspection.gui;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.OfflinePlayer;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.jetbrains.annotations.NotNull;
import ru.undying.inspection.UndyingInspection;
import ru.undying.inspection.config.GUIConfig;
import ru.undying.inspection.models.InspectionRequest;
import ru.undying.inspection.utils.ChatUtil;
import ru.undying.inspection.utils.ItemBuilder;
import ru.undying.inspection.utils.ItemSerializer;

import java.io.File;
import java.io.IOException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Collectors;

public class WinnersSelectorGUI implements CustomGUI {
    private final Inventory inventory;
    private final UndyingInspection plugin;
    private final Player viewer;
    private final GUIConfig gui;

    private final Map<Integer, UUID> selectedWinners = new HashMap<>();
    private UUID currentSelectedCandidate = null;

    private List<InspectionRequest> allVisitedCandidates = new ArrayList<>();
    private int currentPage = 1;
    private boolean isFinishing = false;

    public WinnersSelectorGUI(Player viewer) {
        this.viewer = viewer;
        this.plugin = UndyingInspection.getInstance();
        this.gui = plugin.getGuiConfig();

        int size = gui.getInt("winners_gui.size", 54);
        String title = gui.getString("winners_gui.title", "Выбор Победителей");
        this.inventory = Bukkit.createInventory(this, size, ChatUtil.format(title));
    }

    public void open() {
        viewer.sendMessage(ChatUtil.format("<gray>Загрузка кандидатов...</gray>"));
        plugin.getDatabaseManager().getAllRequests().thenAccept(requests -> {
            allVisitedCandidates = requests.stream()
                    .filter(r -> r.getStatus().equalsIgnoreCase("VISITED") || r.getStatus().equalsIgnoreCase("APPROVED"))
                    .collect(Collectors.toList());

            Bukkit.getScheduler().runTask(plugin, () -> {
                render();
                viewer.openInventory(inventory);
            });
        });
    }

    private void render() {
        inventory.clear();
        Map<Integer, Character> mask = gui.parseMask("winners_gui.mask");
        List<Integer> contentSlots = new ArrayList<>();

        for (Map.Entry<Integer, Character> entry : mask.entrySet()) {
            int slot = entry.getKey();
            char c = entry.getValue();

            switch (c) {
                case 'B' -> inventory.setItem(slot, gui.getItemBuilder("winners_gui.fillers.B").tag("action", "none").build());
                case 'F' -> contentSlots.add(slot);
                case 'V' -> inventory.setItem(slot, gui.getItemBuilder("winners_gui.buttons.back_to_host").tag("action", "back_to_host").build());
                case 'A' -> inventory.setItem(slot, gui.getItemBuilder("winners_gui.confirm_button").tag("action", "confirm").build());
            }
        }

        ConfigurationSection pedestals = gui.getConfig().getConfigurationSection("winners_gui.pedestal_slots");
        if (pedestals != null) {
            for (String placeStr : pedestals.getKeys(false)) {
                int place = Integer.parseInt(placeStr);
                int slot = pedestals.getInt(placeStr);

                ItemBuilder builder;
                if (selectedWinners.containsKey(place)) {
                    OfflinePlayer p = Bukkit.getOfflinePlayer(selectedWinners.get(place));
                    builder = new ItemBuilder(Material.PLAYER_HEAD)
                            .skullOwner(p.getUniqueId())
                            .name("<yellow>" + place + " Место: <white>" + p.getName() + "</white></yellow>")
                            .lore("<gray>ЛКМ — Сбросить выбранного игрока</gray>");
                } else {
                    String name = gui.getString("winners_gui.empty_pedestal_item.name", "Место {place}")
                            .replace("{place}", String.valueOf(place));
                    builder = gui.getItemBuilder("winners_gui.empty_pedestal_item").name(name);
                }

                builder.tag("action", "pedestal").tag("place", String.valueOf(place));
                inventory.setItem(slot, builder.build());
            }
        }

        int itemsPerPage = contentSlots.size();
        int maxPages = 1;
        if (itemsPerPage > 0) {
            maxPages = (int) Math.ceil((double) allVisitedCandidates.size() / itemsPerPage);
            if (maxPages == 0) maxPages = 1;
        }

        for (Map.Entry<Integer, Character> entry : mask.entrySet()) {
            int slot = entry.getKey();
            char c = entry.getValue();
            switch (c) {
                case 'N' -> {
                    if (currentPage > 1) {
                        ItemBuilder btn = gui.getItemBuilder("common_buttons.previous_page").tag("action", "prev_page");
                        replaceLorePage(btn, currentPage - 1);
                        inventory.setItem(slot, btn.build());
                    } else {
                        inventory.setItem(slot, gui.getItemBuilder("common_buttons.no_previous_page").tag("action", "none").build());
                    }
                }
                case 'P' -> {
                    if (currentPage < maxPages) {
                        ItemBuilder btn = gui.getItemBuilder("common_buttons.next_page").tag("action", "next_page");
                        replaceLorePage(btn, currentPage + 1);
                        inventory.setItem(slot, btn.build());
                    } else {
                        inventory.setItem(slot, gui.getItemBuilder("common_buttons.no_next_page").tag("action", "none").build());
                    }
                }
            }
        }

        if (itemsPerPage > 0) {
            int startIndex = (currentPage - 1) * itemsPerPage;
            int endIndex = Math.min(startIndex + itemsPerPage, allVisitedCandidates.size());

            int slotIndex = 0;
            for (int i = startIndex; i < endIndex; i++) {
                InspectionRequest req = allVisitedCandidates.get(i);

                boolean isSelected = req.getUuid().equals(currentSelectedCandidate);
                String prefix = isSelected ? "<green>▶ ВЫБРАН ◀ </green>" : "";

                ItemStack head = new ItemBuilder(Material.PLAYER_HEAD)
                        .skullOwner(req.getUuid())
                        .name(prefix + "<gold>" + req.getPlayerName() + "</gold>")
                        .lore("<gray>ЛКМ — Выбрать для назначения призового места</gray>")
                        .tag("action", "candidate")
                        .tag("target_uuid", req.getUuid().toString())
                        .build();

                inventory.setItem(contentSlots.get(slotIndex), head);
                slotIndex++;
            }
        }
    }

    private void replaceLorePage(ItemBuilder builder, int page) {
        ItemStack temp = builder.build();
        ItemMeta meta = temp.getItemMeta();
        if (meta != null && meta.hasLore() && meta.lore() != null) {
            List<net.kyori.adventure.text.Component> newLore = new ArrayList<>();
            for (net.kyori.adventure.text.Component comp : meta.lore()) {
                String plain = ChatUtil.toLegacy(comp);
                newLore.add(ChatUtil.format(plain.replace("{page}", String.valueOf(page))));
            }
            meta.lore(newLore);
            temp.setItemMeta(meta);
            builder.lore(new ArrayList<>());
        }
    }

    @Override
    public void onClick(InventoryClickEvent event) {
        ItemStack clicked = event.getCurrentItem();
        if (clicked == null || clicked.getType().isAir() || !clicked.hasItemMeta()) return;

        ItemMeta meta = clicked.getItemMeta();
        NamespacedKey actionKey = new NamespacedKey(plugin, "action");
        if (!meta.getPersistentDataContainer().has(actionKey, PersistentDataType.STRING)) return;

        String action = meta.getPersistentDataContainer().get(actionKey, PersistentDataType.STRING);
        if (action == null) return;

        switch (action) {
            case "prev_page" -> {
                currentPage--;
                render();
            }
            case "next_page" -> {
                currentPage++;
                render();
            }
            case "back_to_host" -> {
                viewer.closeInventory();
                new HostGUI(viewer).open();
            }
            case "candidate" -> {
                String uuidStr = meta.getPersistentDataContainer().get(new NamespacedKey(plugin, "target_uuid"), PersistentDataType.STRING);
                if (uuidStr != null) {
                    currentSelectedCandidate = UUID.fromString(uuidStr);
                    render();
                }
            }
            case "pedestal" -> {
                String placeStr = meta.getPersistentDataContainer().get(new NamespacedKey(plugin, "place"), PersistentDataType.STRING);
                if (placeStr != null) {
                    int place = Integer.parseInt(placeStr);
                    if (currentSelectedCandidate != null) {
                        selectedWinners.values().removeIf(uuid -> uuid.equals(currentSelectedCandidate));
                        selectedWinners.put(place, currentSelectedCandidate);
                        currentSelectedCandidate = null;
                    } else if (selectedWinners.containsKey(place)) {
                        selectedWinners.remove(place);
                    }
                    render();
                }
            }
            case "confirm" -> {
                int requiredWinners = plugin.getConfig().getInt("settings.winners_count", 3);
                if (selectedWinners.size() < requiredWinners && selectedWinners.size() < allVisitedCandidates.size()) {
                    String prefix = plugin.getMessagesConfig().getString("prefix", "");
                    viewer.sendMessage(ChatUtil.format(prefix + "<red>Вы не распределили все доступные призовые места!</red>"));
                    return;
                }
                finishInspection();
            }
        }
    }

    private void finishInspection() {
        isFinishing = true;
        viewer.closeInventory();

        String prefix = plugin.getMessagesConfig().getString("prefix", "");
        viewer.sendMessage(ChatUtil.format(prefix + "<green>Подведение итогов начато...</green>"));

        FileConfiguration config = plugin.getConfig();
        String currentTopic = config.getString("settings.current_topic", "Не установлена");

        saveStatistics(currentTopic);

        CompletableFuture.runAsync(() -> {
            for (Map.Entry<Integer, UUID> entry : selectedWinners.entrySet()) {
                int place = entry.getKey();
                UUID winnerUuid = entry.getValue();

                ConfigurationSection rewardSection = config.getConfigurationSection("rewards." + place);
                if (rewardSection == null) continue;

                if (rewardSection.isList("commands")) {
                    List<?> rawList = rewardSection.getList("commands");
                    if (rawList != null && !rawList.isEmpty()) {
                        if (rawList.get(0) instanceof String) {
                            for (String cmd : rewardSection.getStringList("commands")) {
                                String payload = cmd + "|||LEGACY";
                                plugin.getDatabaseManager().saveReward(winnerUuid, place, "COMMAND", payload).join();
                            }
                        } else if (rawList.get(0) instanceof Map) {
                            List<Map<?, ?>> commandsList = rewardSection.getMapList("commands");
                            for (Map<?, ?> cmdMap : commandsList) {
                                String cmd = cmdMap.get("command") != null ? cmdMap.get("command").toString() : "";
                                String matStr = cmdMap.get("material") != null ? cmdMap.get("material").toString() : "PAPER";
                                String name = cmdMap.get("name") != null ? cmdMap.get("name").toString() : null;

                                @SuppressWarnings("unchecked")
                                List<String> lore = cmdMap.get("lore") instanceof List ? (List<String>) cmdMap.get("lore") : new ArrayList<>();

                                Material mat = Material.matchMaterial(matStr);
                                ItemBuilder builder = new ItemBuilder(mat != null ? mat : Material.PAPER);
                                if (name != null) builder.name(name);
                                if (!lore.isEmpty()) builder.lore(lore);

                                String base64Icon = ItemSerializer.toBase64(builder.build());
                                String payload = cmd + "|||" + base64Icon;

                                plugin.getDatabaseManager().saveReward(winnerUuid, place, "COMMAND", payload).join();
                            }
                        }
                    }
                }

                if (rewardSection.isList("items")) {
                    List<Map<?, ?>> itemsList = rewardSection.getMapList("items");
                    for (Map<?, ?> itemMap : itemsList) {
                        String matStr = itemMap.get("material") != null ? itemMap.get("material").toString() : "DIRT";
                        int amount = itemMap.get("amount") != null ? Integer.parseInt(itemMap.get("amount").toString()) : 1;
                        String name = itemMap.get("name") != null ? itemMap.get("name").toString() : null;

                        @SuppressWarnings("unchecked")
                        List<String> lore = itemMap.get("lore") instanceof List ? (List<String>) itemMap.get("lore") : new ArrayList<>();

                        Material mat = Material.matchMaterial(matStr);
                        ItemBuilder builder = new ItemBuilder(mat != null ? mat : Material.DIRT, amount);
                        if (name != null) builder.name(name);
                        if (!lore.isEmpty()) builder.lore(lore);

                        String base64 = ItemSerializer.toBase64(builder.build());
                        plugin.getDatabaseManager().saveReward(winnerUuid, place, "ITEM", base64).join();
                    }
                }

                Player onlineWinner = Bukkit.getPlayer(winnerUuid);
                if (onlineWinner != null && onlineWinner.isOnline()) {
                    String notifyMsg = plugin.getMessagesConfig().getString("rewards.notify_on_join", "");
                    onlineWinner.sendMessage(ChatUtil.format(prefix + notifyMsg));
                }
            }

            Bukkit.getScheduler().runTask(plugin, () -> {
                List<String> broadcastLines = plugin.getMessagesConfig().getStringList("inspection.finished_broadcast");
                for (String line : broadcastLines) {
                    String formattedLine = line.replace("{topic}", currentTopic);
                    for (int i = 1; i <= 3; i++) {
                        String winnerName = selectedWinners.containsKey(i) ? Bukkit.getOfflinePlayer(selectedWinners.get(i)).getName() : "Никто";
                        formattedLine = formattedLine.replace("{winner_" + i + "}", winnerName != null ? winnerName : "Никто");
                    }
                    Bukkit.broadcast(ChatUtil.format(formattedLine));
                }

                config.set("settings.current_topic", "Не установлена");
                plugin.saveConfig();

                if (plugin.getBossBarManager() != null) {
                    plugin.getBossBarManager().stopSession();
                }

                plugin.getDatabaseManager().clearAllRequests().thenRun(() -> {
                    viewer.sendMessage(ChatUtil.format(prefix + "<green>Обход успешно завершен, награды начислены!</green>"));
                });
            });
        });
    }

    private void saveStatistics(String topic) {
        File statsFile = new File(plugin.getDataFolder(), "history_stats.yml");
        YamlConfiguration statsConfig = YamlConfiguration.loadConfiguration(statsFile);

        String dateKey = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm"));
        String path = "inspections_history." + dateKey;

        statsConfig.set(path + ".topic", topic);
        statsConfig.set(path + ".conducted_by", viewer.getName());

        plugin.getDatabaseManager().getAllRequests().thenAccept(allReqs -> {
            int total = allReqs.size();
            int approved = (int) allReqs.stream().filter(r -> r.getStatus().equalsIgnoreCase("APPROVED") || r.getStatus().equalsIgnoreCase("VISITED")).count();

            statsConfig.set(path + ".total_applications", total);
            statsConfig.set(path + ".approved_applications", approved);

            for (Map.Entry<Integer, UUID> entry : selectedWinners.entrySet()) {
                statsConfig.set(path + ".winners." + entry.getKey() + "_place", Bukkit.getOfflinePlayer(entry.getValue()).getName());
            }

            try {
                statsConfig.save(statsFile);
            } catch (IOException e) {
                plugin.getLogger().severe("Could not save history_stats.yml!");
            }
        });
    }

    @Override
    public void onClose(InventoryCloseEvent event) {
        if (!isFinishing) {
            selectedWinners.clear();
            allVisitedCandidates.clear();
        }
    }

    @Override
    public @NotNull Inventory getInventory() {
        return inventory;
    }
}