package ru.undying.inspection.config;

import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import ru.undying.inspection.UndyingInspection;
import ru.undying.inspection.utils.ItemBuilder;

import java.io.File;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class GUIConfig {
    private final UndyingInspection plugin;
    private FileConfiguration config;
    private File file;

    public GUIConfig(UndyingInspection plugin) {
        this.plugin = plugin;
        load();
    }

    public void load() {
        file = new File(plugin.getDataFolder(), "gui.yml");
        if (!file.exists()) {
            plugin.saveResource("gui.yml", false);
        }
        config = YamlConfiguration.loadConfiguration(file);
    }

    public FileConfiguration getConfig() {
        return config;
    }

    public String getString(String path, String def) {
        return config.getString(path, def);
    }

    public int getInt(String path, int def) {
        return config.getInt(path, def);
    }

    public List<String> getStringList(String path) {
        return config.getStringList(path);
    }

    /**
     * Создает ItemBuilder на основе секции конфига.
     * @param path Путь до предмета в gui.yml
     * @return ItemBuilder
     */
    public ItemBuilder getItemBuilder(String path) {
        ConfigurationSection section = config.getConfigurationSection(path);
        if (section == null) return new ItemBuilder(Material.STONE).name("<red>ОШИБКА: " + path + "</red>");

        String matName = section.getString("material", "STONE");
        Material material = Material.matchMaterial(matName);
        if (material == null) material = Material.STONE;

        ItemBuilder builder = new ItemBuilder(material);

        String name = section.getString("name");
        if (name != null) builder.name(name);

        List<String> lore = section.getStringList("lore");
        if (lore != null && !lore.isEmpty()) builder.lore(lore);

        return builder;
    }

    /**
     * Парсинг маски инвентаря
     * @param maskPath Путь до маски (список строк)
     * @return Карта: Слот -> Символ маски (B, F, N, P, C и т.д.)
     */
    public Map<Integer, Character> parseMask(String maskPath) {
        Map<Integer, Character> slotMap = new HashMap<>();
        List<String> maskLines = config.getStringList(maskPath);

        if (maskLines == null || maskLines.isEmpty()) return slotMap;

        int slot = 0;
        for (String line : maskLines) {
            String[] chars = line.split(" ");
            for (String c : chars) {
                if (!c.isEmpty()) {
                    slotMap.put(slot, c.charAt(0));
                }
                slot++;
            }
        }
        return slotMap;
    }
}