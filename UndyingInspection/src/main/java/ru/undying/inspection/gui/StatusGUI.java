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
import ru.undying.inspection.models.InspectionRequest;
import ru.undying.inspection.utils.ChatUtil;
import ru.undying.inspection.utils.ItemBuilder;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public class StatusGUI implements CustomGUI {
    private final Inventory inventory;
    private final UndyingInspection plugin;
    private final Player viewer;
    private final GUIConfig gui;

    private InspectionRequest currentRequest = null;

    public StatusGUI(Player viewer) {
        this.viewer = viewer;
        this.plugin = UndyingInspection.getInstance();
        this.gui = plugin.getGuiConfig();

        int size = gui.getInt("status_gui.size", 45);
        String title = gui.getString("status_gui.title", "Ваша Заявка на Обход");
        this.inventory = Bukkit.createInventory(this, size, ChatUtil.format(title));
    }

    public void open() {
        viewer.sendMessage(ChatUtil.format("<gray>Получение статуса заявки...</gray>"));

        plugin.getDatabaseManager().getAllRequests().thenAccept(requests -> {
            this.currentRequest = requests.stream()
                    .filter(r -> r.getUuid().equals(viewer.getUniqueId()))
                    .findFirst()
                    .orElse(null);

            Bukkit.getScheduler().runTask(plugin, () -> {
                render();
                viewer.openInventory(inventory);
            });
        });
    }

    private void render() {
        inventory.clear();
        Map<Integer, Character> mask = gui.parseMask("status_gui.mask");

        // 1. Заполняем фоновые стекла B и F во все базовые и функциональные места
        for (Map.Entry<Integer, Character> entry : mask.entrySet()) {
            int slot = entry.getKey();
            char c = entry.getValue();

            switch (c) {
                case 'B' -> inventory.setItem(slot, gui.getItemBuilder("status_gui.fillers.B").tag("action", "none").build());
                case 'F', 'I', 'C', 'R' -> {
                    if (gui.getConfig().contains("status_gui.fillers.F")) {
                        inventory.setItem(slot, gui.getItemBuilder("status_gui.fillers.F").tag("action", "none").build());
                    }
                }
                case 'X' -> inventory.setItem(slot, gui.getItemBuilder("common_buttons.close").tag("action", "close").build());
            }
        }

        // 2. Если заявки нет — выводим только центральное сообщение "Заявка не найдена"
        if (currentRequest == null) {
            inventory.setItem(22, gui.getItemBuilder("status_gui.no_application_item").tag("action", "none").build());
            return;
        }

        // 3. Если заявка есть — поверх стекол в слоты I, C, R рендерим функциональные кнопки
        String currentTopic = plugin.getConfig().getString("settings.current_topic", "Не установлена");
        String statusFormatted = formatStatus(currentRequest.getStatus());
        String rejectReason = currentRequest.getRejectReason() != null ? currentRequest.getRejectReason() : "";
        String rejectLine = currentRequest.getStatus().equalsIgnoreCase("REJECTED")
                ? "<red>Причина отказа:</red> <white>" + rejectReason + "</white>"
                : "";

        for (Map.Entry<Integer, Character> entry : mask.entrySet()) {
            int slot = entry.getKey();
            char c = entry.getValue();

            switch (c) {
                case 'I' -> {
                    String name = gui.getString("status_gui.info_card.name", "<gold>Информация</gold>");
                    List<String> rawLore = gui.getStringList("status_gui.info_card.lore");
                    List<String> formattedLore = new ArrayList<>();
                    for (String line : rawLore) {
                        if (line.contains("{reject_reason_line}")) {
                            if (!rejectLine.isEmpty()) formattedLore.add(rejectLine);
                            continue;
                        }
                        formattedLore.add(line
                                .replace("{topic}", currentTopic)
                                .replace("{x}", String.valueOf((int) currentRequest.getLocation().getX()))
                                .replace("{y}", String.valueOf((int) currentRequest.getLocation().getY()))
                                .replace("{z}", String.valueOf((int) currentRequest.getLocation().getZ()))
                                .replace("{description}", currentRequest.getDescription() != null ? currentRequest.getDescription() : "Нет")
                                .replace("{status_formatted}", statusFormatted)
                        );
                    }
                    ItemBuilder builder = gui.getItemBuilder("status_gui.info_card")
                            .name(name)
                            .lore(formattedLore)
                            .tag("action", "none");
                    if (gui.getString("status_gui.info_card.material", "").equalsIgnoreCase("PLAYER_HEAD")) {
                        builder.skullOwner(viewer.getUniqueId());
                    }
                    inventory.setItem(slot, builder.build());
                }
                case 'C' -> inventory.setItem(slot, gui.getItemBuilder("status_gui.buttons.reapply_location").tag("action", "reapply").build());
                case 'R' -> inventory.setItem(slot, gui.getItemBuilder("status_gui.buttons.cancel_application").tag("action", "cancel").build());
            }
        }
    }

    private String formatStatus(String rawStatus) {
        return switch (rawStatus.toUpperCase()) {
            case "PENDING" -> "<yellow>Ожидает проверки</yellow>";
            case "APPROVED" -> "<green>Одобрено модератором</green>";
            case "REJECTED" -> "<red>Отклонено</red>";
            case "VISITED" -> "<gold>Уже просмотрено</gold>";
            default -> "<gray>" + rawStatus + "</gray>";
        };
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
            case "reapply" -> {
                if (plugin.getConfig().getBoolean("settings.is_locked") && !viewer.hasPermission("undyinginspection.mod")) {
                    viewer.sendMessage(ChatUtil.format(plugin.getMessagesConfig().getString("apply.frozen", "<red>Заявки заморожены!</red>")));
                    viewer.closeInventory();
                    return;
                }
                org.bukkit.Location loc = viewer.getLocation();
                viewer.performCommand("inspection reapply " + loc.getBlockX() + " " + loc.getBlockY() + " " + loc.getBlockZ());
                viewer.closeInventory();
            }
            case "cancel" -> {
                if (plugin.getConfig().getBoolean("settings.is_locked") && !viewer.hasPermission("undyinginspection.mod")) {
                    viewer.sendMessage(ChatUtil.format(plugin.getMessagesConfig().getString("apply.frozen", "<red>Заявки заморожены!</red>")));
                    viewer.closeInventory();
                    return;
                }
                viewer.performCommand("inspection cancel");
                viewer.closeInventory();
            }
        }
    }

    @Override
    public void onClose(InventoryCloseEvent event) {
        currentRequest = null;
    }

    @Override
    public @NotNull Inventory getInventory() {
        return inventory;
    }
}