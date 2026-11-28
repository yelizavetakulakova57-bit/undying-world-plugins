package ru.undying.inspection.gui;

import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import ru.undying.inspection.UndyingInspection;
import ru.undying.inspection.config.GUIConfig;
import ru.undying.inspection.listeners.ChatRejectListener;
import ru.undying.inspection.models.InspectionRequest;
import ru.undying.inspection.utils.ChatUtil;
import ru.undying.inspection.utils.ItemBuilder;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

public class ModGUI implements CustomGUI {
    private final Inventory inventory;
    private final UndyingInspection plugin;
    private final Player viewer;
    private final GUIConfig gui;

    private List<InspectionRequest> pendingRequests = new ArrayList<>();
    private int currentPage = 1;

    public ModGUI(Player viewer) {
        this.viewer = viewer;
        this.plugin = UndyingInspection.getInstance();
        this.gui = plugin.getGuiConfig();

        int size = gui.getInt("moderation_gui.size", 54);
        String title = gui.getString("moderation_gui.title", "Модерация Заявок");
        this.inventory = Bukkit.createInventory(this, size, ChatUtil.format(title));
    }

    public void open() {
        viewer.sendMessage(ChatUtil.format("<gray>Загрузка заявок...</gray>"));
        loadAndRender();
    }

    private void loadAndRender() {
        plugin.getDatabaseManager().getAllRequests().thenAccept(requests -> {
            pendingRequests = requests.stream()
                    .filter(r -> r.getStatus().equalsIgnoreCase("PENDING"))
                    .collect(Collectors.toList());

            Bukkit.getScheduler().runTask(plugin, () -> {
                render();
                viewer.openInventory(inventory);
            });
        });
    }

    private void render() {
        inventory.clear();
        Map<Integer, Character> mask = gui.parseMask("moderation_gui.mask");
        List<Integer> contentSlots = new ArrayList<>();

        for (Map.Entry<Integer, Character> entry : mask.entrySet()) {
            if (entry.getValue() == 'F') {
                contentSlots.add(entry.getKey());
            }
        }

        int itemsPerPage = contentSlots.size();
        int maxPages = 1;
        if (itemsPerPage > 0 && !pendingRequests.isEmpty()) {
            maxPages = (int) Math.ceil((double) pendingRequests.size() / itemsPerPage);
        }

        for (Map.Entry<Integer, Character> entry : mask.entrySet()) {
            int slot = entry.getKey();
            char c = entry.getValue();

            switch (c) {
                case 'B' -> inventory.setItem(slot, gui.getItemBuilder("moderation_gui.fillers.B").tag("action", "none").build());
                case 'C' -> inventory.setItem(slot, gui.getItemBuilder("common_buttons.close").tag("action", "close").build());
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

        if (pendingRequests.isEmpty()) {
            inventory.setItem(22, gui.getItemBuilder("empty_state_items.moderation_empty").tag("action", "none").build());
            return;
        }

        if (itemsPerPage > 0) {
            int startIndex = (currentPage - 1) * itemsPerPage;
            int endIndex = Math.min(startIndex + itemsPerPage, pendingRequests.size());

            int slotIndex = 0;
            for (int i = startIndex; i < endIndex; i++) {
                InspectionRequest req = pendingRequests.get(i);

                String name = gui.getString("moderation_gui.card_item.name", "")
                        .replace("{player}", req.getPlayerName());

                List<String> rawLore = gui.getStringList("moderation_gui.card_item.lore");
                List<String> formattedLore = new ArrayList<>();
                for (String line : rawLore) {
                    formattedLore.add(line
                            .replace("{description}", req.getDescription() != null ? req.getDescription() : "Нет")
                            .replace("{x}", String.valueOf((int) req.getLocation().getX()))
                            .replace("{y}", String.valueOf((int) req.getLocation().getY()))
                            .replace("{z}", String.valueOf((int) req.getLocation().getZ()))
                    );
                }

                ItemStack item = gui.getItemBuilder("moderation_gui.card_item")
                        .skullOwner(req.getUuid())
                        .name(name)
                        .lore(formattedLore)
                        .tag("action", "request")
                        .tag("target_uuid", req.getUuid().toString())
                        .build();

                inventory.setItem(contentSlots.get(slotIndex), item);
                slotIndex++;
            }
        }
    }

    private void replaceLorePage(ItemBuilder builder, int page) {
        ItemStack temp = builder.build();
        ItemMeta meta = temp.getItemMeta();
        if (meta != null && meta.hasLore()) {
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
            case "request" -> handleRequestClick(meta, event.getClick());
        }
    }

    private void handleRequestClick(ItemMeta meta, ClickType click) {
        NamespacedKey targetKey = new NamespacedKey(plugin, "target_uuid");
        if (!meta.getPersistentDataContainer().has(targetKey, PersistentDataType.STRING)) return;

        String uuidStr = meta.getPersistentDataContainer().get(targetKey, PersistentDataType.STRING);
        if (uuidStr == null) return;

        UUID targetUuid = UUID.fromString(uuidStr);
        InspectionRequest req = pendingRequests.stream().filter(r -> r.getUuid().equals(targetUuid)).findFirst().orElse(null);
        if (req == null) return;

        if (click == ClickType.LEFT) {
            viewer.teleportAsync(req.getLocation());
            String prefix = plugin.getMessagesConfig().getString("prefix", "");
            viewer.sendMessage(ChatUtil.format(prefix + "<green>Телепортация на объект игрока " + req.getPlayerName() + ".</green>"));
            viewer.closeInventory();
        }
        else if (click == ClickType.RIGHT) {
            plugin.getDatabaseManager().updateRequestStatus(req.getUuid(), "APPROVED", null).thenRun(() -> {
                String prefix = plugin.getMessagesConfig().getString("prefix", "");
                String msg = plugin.getMessagesConfig().getString("mod.approved", "<green>Одобрено!</green>").replace("{player}", req.getPlayerName());
                viewer.sendMessage(ChatUtil.format(prefix + msg));
                Bukkit.getScheduler().runTask(plugin, this::loadAndRender);
            });
        }
        else if (click == ClickType.DROP || click == ClickType.SHIFT_RIGHT) {
            viewer.closeInventory();
            ChatRejectListener.addPendingRejection(viewer, req.getUuid());
            String prefix = plugin.getMessagesConfig().getString("prefix", "");
            String msg = plugin.getMessagesConfig().getString("mod.enter_reason", "<yellow>Введите причину отказа в чат:</yellow>");
            viewer.sendMessage(ChatUtil.format(prefix + msg));
        }
    }

    @Override
    public void onClose(InventoryCloseEvent event) {
        pendingRequests.clear();
    }

    @Override
    public Inventory getInventory() {
        return inventory;
    }
}