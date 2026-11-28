package ru.undyingparticles.gui;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.jetbrains.annotations.NotNull;
import ru.undyingparticles.UndyingParticles;
import ru.undyingparticles.model.PlayerParticleData;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class ParticleGUI implements InventoryHolder {

    private final UndyingParticles plugin;
    private final Inventory inventory;
    private final Player player;
    private final MiniMessage mm = MiniMessage.miniMessage();

    private final Map<Integer, String> slotToParticleId = new HashMap<>();

    private int clearSlot = -1;
    private int shapeSlot = -1;
    private int closeSlot = -1;

    public ParticleGUI(UndyingParticles plugin, Player player) {
        this.plugin = plugin;
        this.player = player;

        FileConfiguration config = plugin.getConfigManager().getConfig();
        // Берем размер из конфига. По умолчанию теперь 45 слотов.
        int size = config.getInt("gui.size", 45);
        String titleRaw = config.getString("gui.title", "<bold><gradient:dark_gray:black>Выбор частиц</gradient></bold>");

        this.inventory = Bukkit.createInventory(this, size, mm.deserialize(titleRaw));
        setupItems();
    }

    private void setupItems() {
        FileConfiguration config = plugin.getConfigManager().getConfig();

        // 1. Установка декоративного фона (Стекло)
        String fillerMatName = config.getString("gui.filler.material", "GRAY_STAINED_GLASS_PANE");
        Material fillerMat = Material.matchMaterial(fillerMatName);
        if (fillerMat == null) fillerMat = Material.GRAY_STAINED_GLASS_PANE;

        ItemStack fillerItem = new ItemStack(fillerMat);
        ItemMeta fillerMeta = fillerItem.getItemMeta();
        if (fillerMeta != null) {
            String fillerName = config.getString("gui.filler.name", " ");
            fillerMeta.displayName(mm.deserialize(fillerName));
            fillerItem.setItemMeta(fillerMeta);
        }

        // Заполняем весь инвентарь стеклом перед отрисовкой кнопок
        for (int i = 0; i < inventory.getSize(); i++) {
            inventory.setItem(i, fillerItem);
        }

        // 2. Читаем настройки для заблокированных частиц
        String lockedMatName = config.getString("gui.locked.material", "GRAY_DYE");
        Material lockedMaterial = Material.matchMaterial(lockedMatName);
        if (lockedMaterial == null) lockedMaterial = Material.GRAY_DYE;

        List<String> lockedLoreFormat = config.getStringList("gui.locked.lore");
        if (lockedLoreFormat.isEmpty()) {
            lockedLoreFormat = List.of("", "<red>❌ Недоступно</red>", "<gray>Требуется ранг: <rank>");
        }

        // 3. Установка частиц (поверх стекла)
        ConfigurationSection particlesSection = config.getConfigurationSection("particles");
        if (particlesSection != null) {
            for (String key : particlesSection.getKeys(false)) {
                int slot = particlesSection.getInt(key + ".slot", -1);
                if (slot < 0 || slot >= inventory.getSize()) continue;

                String materialName = particlesSection.getString(key + ".material", "STONE");
                String name = particlesSection.getString(key + ".name", key);
                List<String> loreRaw = particlesSection.getStringList(key + ".lore");
                String permission = particlesSection.getString(key + ".permission");
                String requiredRank = particlesSection.getString(key + ".required-rank", "<red>Undying</red>");

                boolean hasPerm = permission == null || player.hasPermission(permission) || player.hasPermission("undyingparticles.effect.*");

                Material mat = Material.matchMaterial(materialName);
                if (mat == null) mat = Material.STONE;

                if (!hasPerm) {
                    mat = lockedMaterial;
                }

                ItemStack item = new ItemStack(mat);
                ItemMeta meta = item.getItemMeta();
                if (meta != null) {
                    meta.displayName(mm.deserialize(name));

                    List<Component> lore = new ArrayList<>();
                    for (String l : loreRaw) {
                        lore.add(mm.deserialize(l));
                    }

                    if (!hasPerm) {
                        for (String lockedLine : lockedLoreFormat) {
                            lore.add(mm.deserialize(lockedLine.replace("<rank>", requiredRank)));
                        }
                    }
                    meta.lore(lore);
                }
                item.setItemMeta(meta);
                inventory.setItem(slot, item);
                slotToParticleId.put(slot, key);
            }
        }

        // 4. Установка системных кнопок
        // Кнопка очистки
        clearSlot = config.getInt("gui.buttons.clear.slot", inventory.getSize() - 6);
        if (isValidSlot(clearSlot)) {
            Material mat = getMaterial(config.getString("gui.buttons.clear.material"), Material.BARRIER);
            ItemStack item = new ItemStack(mat);
            ItemMeta meta = item.getItemMeta();
            meta.displayName(mm.deserialize(config.getString("gui.buttons.clear.name", "<red><bold>Очистить частицы")));
            item.setItemMeta(meta);
            inventory.setItem(clearSlot, item);
        }

        // Кнопка смены формы
        shapeSlot = config.getInt("gui.buttons.shape.slot", inventory.getSize() - 5);
        if (isValidSlot(shapeSlot)) {
            PlayerParticleData data = plugin.getDataManager().getPlayerData(player.getUniqueId());
            String currentShapeName = (data != null && data.getActiveShape() != null) ? data.getActiveShape().getDisplayName() : "След";

            Material mat = getMaterial(config.getString("gui.buttons.shape.material"), Material.ARMOR_STAND);
            ItemStack item = new ItemStack(mat);
            ItemMeta meta = item.getItemMeta();
            meta.displayName(mm.deserialize(config.getString("gui.buttons.shape.name", "<gold><bold>Сменить форму")));
            meta.lore(List.of(
                    mm.deserialize("<gray>Текущая форма: <yellow>" + currentShapeName),
                    Component.empty(),
                    mm.deserialize("<yellow>Нажмите, чтобы переключить!")
            ));
            item.setItemMeta(meta);
            inventory.setItem(shapeSlot, item);
        }

        // Кнопка закрытия
        closeSlot = config.getInt("gui.buttons.close.slot", inventory.getSize() - 4);
        if (isValidSlot(closeSlot)) {
            Material mat = getMaterial(config.getString("gui.buttons.close.material"), Material.RED_STAINED_GLASS_PANE);
            ItemStack item = new ItemStack(mat);
            ItemMeta meta = item.getItemMeta();
            meta.displayName(mm.deserialize(config.getString("gui.buttons.close.name", "<dark_red><bold>Закрыть")));
            item.setItemMeta(meta);
            inventory.setItem(closeSlot, item);
        }
    }

    private boolean isValidSlot(int slot) {
        return slot >= 0 && slot < inventory.getSize();
    }

    private Material getMaterial(String name, Material def) {
        if (name == null) return def;
        Material m = Material.matchMaterial(name);
        return m != null ? m : def;
    }

    public void open() {
        player.openInventory(inventory);
    }

    public Map<Integer, String> getSlotToParticleId() {
        return slotToParticleId;
    }

    public int getClearSlot() { return clearSlot; }
    public int getShapeSlot() { return shapeSlot; }
    public int getCloseSlot() { return closeSlot; }

    @Override
    public @NotNull Inventory getInventory() {
        return inventory;
    }
}