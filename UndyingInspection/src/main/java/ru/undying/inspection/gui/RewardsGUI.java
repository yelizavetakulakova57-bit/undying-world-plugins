package ru.undying.inspection.gui;

import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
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
import ru.undying.inspection.utils.ChatUtil;
import ru.undying.inspection.utils.ItemBuilder;
import ru.undying.inspection.utils.ItemSerializer;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

public class RewardsGUI implements CustomGUI {
    private final Inventory inventory;
    private final UndyingInspection plugin;
    private final Player viewer;
    private final GUIConfig gui;

    private static class RewardEntry {
        final int id;
        final String type;
        final String rawData;
        final ItemStack itemStack;

        RewardEntry(int id, String type, String rawData, ItemStack itemStack) {
            this.id = id;
            this.type = type;
            this.rawData = rawData;
            this.itemStack = itemStack;
        }
    }

    private final List<RewardEntry> pendingRewards = new ArrayList<>();
    private int currentPage = 1;

    public RewardsGUI(Player viewer) {
        this.viewer = viewer;
        this.plugin = UndyingInspection.getInstance();
        this.gui = plugin.getGuiConfig();

        int size = gui.getInt("rewards_gui.size", 54);
        String title = gui.getString("rewards_gui.title", "Ваши Награды");
        this.inventory = Bukkit.createInventory(this, size, ChatUtil.format(title));
    }

    public void open() {
        viewer.sendMessage(ChatUtil.format("<gray>Поиск наград...</gray>"));

        CompletableFuture.runAsync(() -> {
            pendingRewards.clear();
            String sql = "SELECT id, reward_type, reward_data FROM inspection_rewards WHERE uuid = ? AND claimed = 0";
            try (Connection conn = DriverManager.getConnection("jdbc:sqlite:" + plugin.getDataFolder() + "/database.db");
                 PreparedStatement pstmt = conn.prepareStatement(sql)) {

                pstmt.setString(1, viewer.getUniqueId().toString());
                ResultSet rs = pstmt.executeQuery();

                while (rs.next()) {
                    int id = rs.getInt("id");
                    String type = rs.getString("reward_type");
                    String data = rs.getString("reward_data");

                    if (type.equals("COMMAND")) {
                        pendingRewards.add(new RewardEntry(id, type, data, null));
                    } else if (type.equals("ITEM")) {
                        ItemStack item = ItemSerializer.fromBase64(data);
                        pendingRewards.add(new RewardEntry(id, type, data, item));
                    }
                }

                Bukkit.getScheduler().runTask(plugin, () -> {
                    render();
                    viewer.openInventory(inventory);
                });

            } catch (Exception e) {
                plugin.getLogger().severe("Error loading rewards for GUI: " + e.getMessage());
            }
        });
    }

    private void render() {
        inventory.clear();
        Map<Integer, Character> mask = gui.parseMask("rewards_gui.mask");
        List<Integer> contentSlots = new ArrayList<>();

        for (Map.Entry<Integer, Character> entry : mask.entrySet()) {
            int slot = entry.getKey();
            char c = entry.getValue();

            switch (c) {
                case 'B' -> inventory.setItem(slot, gui.getItemBuilder("rewards_gui.fillers.B").tag("action", "none").build());
                case 'C' -> inventory.setItem(slot, gui.getItemBuilder("common_buttons.close").tag("action", "close").build());
                case 'A' -> inventory.setItem(slot, gui.getItemBuilder("rewards_gui.claim_all_button").tag("action", "claim_all").build());
                case 'F' -> contentSlots.add(slot);
            }
        }

        if (pendingRewards.isEmpty()) {
            inventory.setItem(22, gui.getItemBuilder("empty_state_items.rewards_empty").tag("action", "none").build());
            return;
        }

        int itemsPerPage = contentSlots.size();
        int maxPages = 1;
        if (itemsPerPage > 0) {
            maxPages = (int) Math.ceil((double) pendingRewards.size() / itemsPerPage);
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
            int endIndex = Math.min(startIndex + itemsPerPage, pendingRewards.size());

            int slotIndex = 0;
            for (int i = startIndex; i < endIndex; i++) {
                RewardEntry reward = pendingRewards.get(i);
                ItemStack displayItem;

                if (reward.type.equals("ITEM") && reward.itemStack != null) {
                    displayItem = reward.itemStack.clone();
                    ItemMeta meta = displayItem.getItemMeta();
                    if (meta != null) {
                        meta.getPersistentDataContainer().set(new NamespacedKey(plugin, "action"), PersistentDataType.STRING, "claim_single");
                        meta.getPersistentDataContainer().set(new NamespacedKey(plugin, "reward_id"), PersistentDataType.STRING, String.valueOf(reward.id));
                        displayItem.setItemMeta(meta);
                    }
                } else {
                    String[] parts = reward.rawData.split("\\|\\|\\|");
                    String cmd = parts[0];
                    String iconData = parts.length > 1 ? parts[1] : "LEGACY";

                    if (iconData.equals("LEGACY")) {
                        ItemBuilder b = gui.getItemBuilder("rewards_gui.command_reward_item")
                                .tag("action", "claim_single")
                                .tag("reward_id", String.valueOf(reward.id));

                        ItemStack temp = b.build();
                        ItemMeta meta = temp.getItemMeta();
                        if (meta != null && meta.hasLore() && meta.lore() != null) {
                            List<net.kyori.adventure.text.Component> newLore = new ArrayList<>();
                            for (net.kyori.adventure.text.Component comp : meta.lore()) {
                                String plain = ChatUtil.toLegacy(comp);
                                newLore.add(ChatUtil.format(plain.replace("{command}", cmd)));
                            }
                            meta.lore(newLore);
                            temp.setItemMeta(meta);
                        }
                        displayItem = temp;
                    } else {
                        displayItem = ItemSerializer.fromBase64(iconData);
                        ItemMeta meta = displayItem.getItemMeta();
                        if (meta != null) {
                            meta.getPersistentDataContainer().set(new NamespacedKey(plugin, "action"), PersistentDataType.STRING, "claim_single");
                            meta.getPersistentDataContainer().set(new NamespacedKey(plugin, "reward_id"), PersistentDataType.STRING, String.valueOf(reward.id));
                            displayItem.setItemMeta(meta);
                        }
                    }
                }

                inventory.setItem(contentSlots.get(slotIndex), displayItem);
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
            case "close" -> viewer.closeInventory();
            case "prev_page" -> {
                currentPage--;
                render();
            }
            case "next_page" -> {
                currentPage++;
                render();
            }
            case "claim_all" -> claimAllRewards();
            case "claim_single" -> {
                NamespacedKey idKey = new NamespacedKey(plugin, "reward_id");
                if (meta.getPersistentDataContainer().has(idKey, PersistentDataType.STRING)) {
                    String idStr = meta.getPersistentDataContainer().get(idKey, PersistentDataType.STRING);
                    if (idStr != null) {
                        claimSingleReward(Integer.parseInt(idStr));
                    }
                }
            }
        }
    }

    private void claimSingleReward(int rewardId) {
        RewardEntry target = pendingRewards.stream().filter(r -> r.id == rewardId).findFirst().orElse(null);
        if (target == null) return;

        String prefix = plugin.getMessagesConfig().getString("prefix", "");

        if (target.type.equals("COMMAND")) {
            String[] parts = target.rawData.split("\\|\\|\\|");
            String cmd = parts[0].replace("{player}", viewer.getName());

            Bukkit.getScheduler().runTask(plugin, () -> Bukkit.dispatchCommand(Bukkit.getConsoleSender(), cmd));
            markRewardClaimedInDb(target.id);
            pendingRewards.remove(target);
            render();
            viewer.sendMessage(ChatUtil.format(prefix + "<green>Награда успешно активирована!</green>"));
        } else if (target.type.equals("ITEM")) {
            HashMap<Integer, ItemStack> leftover = viewer.getInventory().addItem(target.itemStack);
            if (leftover.isEmpty()) {
                markRewardClaimedInDb(target.id);
                pendingRewards.remove(target);
                render();
                viewer.sendMessage(ChatUtil.format(prefix + "<green>Предмет перенесен в ваш инвентарь!</green>"));
            } else {
                viewer.sendMessage(ChatUtil.format(prefix + "<red>Освободите место в инвентаре!</red>"));
            }
        }
    }

    private void claimAllRewards() {
        if (pendingRewards.isEmpty()) return;

        String prefix = plugin.getMessagesConfig().getString("prefix", "");
        List<RewardEntry> toRemove = new ArrayList<>();

        for (RewardEntry reward : new ArrayList<>(pendingRewards)) {
            if (reward.type.equals("COMMAND")) {
                String[] parts = reward.rawData.split("\\|\\|\\|");
                String cmd = parts[0].replace("{player}", viewer.getName());

                Bukkit.getScheduler().runTask(plugin, () -> Bukkit.dispatchCommand(Bukkit.getConsoleSender(), cmd));
                markRewardClaimedInDb(reward.id);
                toRemove.add(reward);
            } else if (reward.type.equals("ITEM")) {
                HashMap<Integer, ItemStack> leftover = viewer.getInventory().addItem(reward.itemStack);
                if (leftover.isEmpty()) {
                    markRewardClaimedInDb(reward.id);
                    toRemove.add(reward);
                }
            }
        }

        pendingRewards.removeAll(toRemove);
        render();

        if (pendingRewards.isEmpty()) {
            viewer.sendMessage(ChatUtil.format(prefix + plugin.getMessagesConfig().getString("rewards.claimed", "<green>Все награды забраны!</green>")));
        } else {
            viewer.sendMessage(ChatUtil.format(prefix + plugin.getMessagesConfig().getString("rewards.partial_claimed", "<yellow>Часть наград выдать не удалось, инвентарь заполнен.</yellow>")));
        }
    }

    private void markRewardClaimedInDb(int rewardId) {
        CompletableFuture.runAsync(() -> {
            String sql = "UPDATE inspection_rewards SET claimed = 1 WHERE id = ?";
            try (Connection conn = DriverManager.getConnection("jdbc:sqlite:" + plugin.getDataFolder() + "/database.db");
                 PreparedStatement pstmt = conn.prepareStatement(sql)) {
                pstmt.setInt(1, rewardId);
                pstmt.executeUpdate();
            } catch (Exception e) {
                plugin.getLogger().severe("Error updating reward status in DB: " + e.getMessage());
            }
        });
    }

    @Override
    public void onClose(InventoryCloseEvent event) {
        pendingRewards.clear();
    }

    @Override
    public @NotNull Inventory getInventory() {
        return inventory;
    }
}