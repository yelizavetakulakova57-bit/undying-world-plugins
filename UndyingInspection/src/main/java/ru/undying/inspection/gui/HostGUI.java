package ru.undying.inspection.gui;

import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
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
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

public class HostGUI implements CustomGUI {
    private final Inventory inventory;
    private final UndyingInspection plugin;
    private final Player viewer;
    private final GUIConfig gui;

    private List<InspectionRequest> validRequests = new ArrayList<>();
    private int currentPage = 1;

    public HostGUI(Player viewer) {
        this.viewer = viewer;
        this.plugin = UndyingInspection.getInstance();
        this.gui = plugin.getGuiConfig();

        int size = gui.getInt("inspection_gui.size", 54);
        String title = gui.getString("inspection_gui.title", "Управление Обходом");
        this.inventory = Bukkit.createInventory(this, size, ChatUtil.format(title));
    }

    public void open() {
        viewer.sendMessage(ChatUtil.format("<gray>Загрузка списка обхода...</gray>"));
        loadAndRender();
    }

    private void loadAndRender() {
        plugin.getDatabaseManager().getAllRequests().thenAccept(requests -> {
            validRequests = requests.stream()
                    .filter(r -> r.getStatus().equalsIgnoreCase("APPROVED") || r.getStatus().equalsIgnoreCase("VISITED"))
                    .collect(Collectors.toList());

            Bukkit.getScheduler().runTask(plugin, () -> {
                render();
                viewer.openInventory(inventory);
            });
        });
    }

    private void render() {
        inventory.clear();
        Map<Integer, Character> mask = gui.parseMask("inspection_gui.mask");
        List<Integer> contentSlots = new ArrayList<>();

        for (Map.Entry<Integer, Character> entry : mask.entrySet()) {
            if (entry.getValue() == 'F') {
                contentSlots.add(entry.getKey());
            }
        }

        int itemsPerPage = contentSlots.size();
        int maxPages = 1;
        if (itemsPerPage > 0 && !validRequests.isEmpty()) {
            maxPages = (int) Math.ceil((double) validRequests.size() / itemsPerPage);
        }

        for (Map.Entry<Integer, Character> entry : mask.entrySet()) {
            int slot = entry.getKey();
            char c = entry.getValue();

            switch (c) {
                case 'B' -> inventory.setItem(slot, gui.getItemBuilder("inspection_gui.fillers.B").tag("action", "none").build());
                case 'C' -> inventory.setItem(slot, gui.getItemBuilder("common_buttons.close").tag("action", "close").build());
                case 'A' -> inventory.setItem(slot, gui.getItemBuilder("inspection_gui.special_buttons.start_inspection").tag("action", "start_session").build());
                case 'S' -> inventory.setItem(slot, gui.getItemBuilder("inspection_gui.special_buttons.next_target").tag("action", "next_target").build());
                case 'W' -> inventory.setItem(slot, gui.getItemBuilder("inspection_gui.special_buttons.finish_winners").tag("action", "finish_winners").build());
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

        if (validRequests.isEmpty()) {
            inventory.setItem(22, gui.getItemBuilder("empty_state_items.inspection_empty").tag("action", "none").build());
            return;
        }

        if (itemsPerPage > 0) {
            int startIndex = (currentPage - 1) * itemsPerPage;
            int endIndex = Math.min(startIndex + itemsPerPage, validRequests.size());

            int slotIndex = 0;
            for (int i = startIndex; i < endIndex; i++) {
                InspectionRequest req = validRequests.get(i);

                String path = req.getStatus().equalsIgnoreCase("APPROVED")
                        ? "inspection_gui.status_cards.approved"
                        : "inspection_gui.status_cards.visited";

                String name = gui.getString(path + ".name", "")
                        .replace("{player}", req.getPlayerName());

                List<String> rawLore = gui.getStringList(path + ".lore");
                List<String> formattedLore = getFormattedLore(rawLore, req);

                ItemBuilder builder = gui.getItemBuilder(path)
                        .name(name)
                        .lore(formattedLore)
                        .tag("action", "request")
                        .tag("target_uuid", req.getUuid().toString());

                if (gui.getString(path + ".material", "").equalsIgnoreCase("PLAYER_HEAD")) {
                    builder.skullOwner(req.getUuid());
                }

                inventory.setItem(contentSlots.get(slotIndex), builder.build());
                slotIndex++;
            }
        }
    }

    private List<String> getFormattedLore(List<String> rawLore, InspectionRequest req) {
        List<String> formattedLore = new ArrayList<>();
        for (String line : rawLore) {
            formattedLore.add(line
                    .replace("{description}", req.getDescription() != null ? req.getDescription() : "Нет")
                    .replace("{x}", String.valueOf((int) req.getLocation().getX()))
                    .replace("{y}", String.valueOf((int) req.getLocation().getY()))
                    .replace("{z}", String.valueOf((int) req.getLocation().getZ()))
            );
        }
        return formattedLore;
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
            case "start_session" -> {
                viewer.closeInventory();
                viewer.performCommand("inspection start");
            }
            case "next_target" -> handleNextBuilding();
            case "finish_winners" -> {
                if (plugin.getBossBarManager() == null || !plugin.getBossBarManager().isSessionActive()) {
                    String prefix = plugin.getMessagesConfig().getString("prefix", "");
                    viewer.sendMessage(ChatUtil.format(prefix + "<red>Нельзя назначить победителей до начала обхода! Сначала запустите обход (/inspection start).</red>"));
                    viewer.closeInventory();
                    return;
                }
                viewer.closeInventory();
                new WinnersSelectorGUI(viewer).open();
            }
            case "request" -> handleRequestClick(meta);
        }
    }

    private void handleNextBuilding() {
        Optional<InspectionRequest> nextOpt = validRequests.stream()
                .filter(r -> r.getStatus().equalsIgnoreCase("APPROVED"))
                .findFirst();

        nextOpt.ifPresentOrElse(
                this::teleportToRequest,
                () -> {
                    String prefix = plugin.getMessagesConfig().getString("prefix", "");
                    viewer.sendMessage(ChatUtil.format(prefix + "<red>Больше нет непросмотренных (APPROVED) заявок!</red>"));
                }
        );
    }

    private void handleRequestClick(ItemMeta meta) {
        NamespacedKey targetKey = new NamespacedKey(plugin, "target_uuid");
        if (!meta.getPersistentDataContainer().has(targetKey, PersistentDataType.STRING)) return;

        String uuidStr = meta.getPersistentDataContainer().get(targetKey, PersistentDataType.STRING);
        if (uuidStr == null) return;

        UUID targetUuid = UUID.fromString(uuidStr);
        InspectionRequest req = validRequests.stream().filter(r -> r.getUuid().equals(targetUuid)).findFirst().orElse(null);
        if (req != null) {
            teleportToRequest(req);
        }
    }

    private void teleportToRequest(InspectionRequest req) {
        viewer.closeInventory();
        viewer.teleportAsync(req.getLocation()).thenAccept(success -> {
            if (success) {
                String prefix = plugin.getMessagesConfig().getString("prefix", "");
                viewer.sendMessage(ChatUtil.format(prefix + "<green>Вы телепортировались к постройке игрока " + req.getPlayerName() + ".</green>"));

                if (req.getStatus().equalsIgnoreCase("APPROVED")) {
                    if (plugin.getBossBarManager() != null && plugin.getBossBarManager().isSessionActive()) {
                        plugin.getDatabaseManager().updateRequestStatus(req.getUuid(), "VISITED", null).thenRun(() -> {
                            plugin.getBossBarManager().updateProgress();
                        });

                        Player owner = Bukkit.getPlayer(req.getUuid());
                        if (owner != null && owner.isOnline()) {
                            String notify = plugin.getMessagesConfig().getString("inspection.notify_build_evaluating", "<gradient:#ffaa00:#ff5500><bold>Ваша постройка прямо сейчас оценивается!</bold></gradient>");
                            owner.sendMessage(ChatUtil.format(prefix + notify));
                            owner.playSound(owner.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1.0f, 1.0f);
                        }
                    }
                }
            }
        });
    }

    @Override
    public void onClose(InventoryCloseEvent event) {
        validRequests.clear();
    }

    @Override
    public @NotNull Inventory getInventory() {
        return inventory;
    }
}