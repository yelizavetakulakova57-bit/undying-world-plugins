package com.undyingworld.undyingfeatures.modules;

import com.undyingworld.undyingfeatures.UndyingFeatures;
import com.undyingworld.undyingfeatures.utils.MessageUtil;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.jetbrains.annotations.NotNull;

public class ItemNameModule implements FeatureModule, CommandExecutor {

    private final UndyingFeatures plugin;
    private final NamespacedKey renamedKey;
    private String cachedSuffix;

    public ItemNameModule(UndyingFeatures plugin) {
        this.plugin = plugin;
        this.renamedKey = new NamespacedKey(plugin, "custom_renamed");
    }

    @Override
    public void onEnable() {
        if (plugin.getCommand("itemname") != null) {
            plugin.getCommand("itemname").setExecutor(this);
        }
        loadConfigCache();
    }

    public void loadConfigCache() {
        this.cachedSuffix = plugin.getConfigManager().getConfig("config.yml").getString("modules.itemedit.name-suffix", " <#8c8c8c>✦");
    }

    @Override
    public void onDisable() {
    }

    @Override
    public String getModuleName() {
        return "ItemNameModule";
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, String[] args) {
        if (!(sender instanceof Player player)) return true;

        if (!player.hasPermission("undyingfeatures.itemname")) {
            player.sendMessage(MessageUtil.parse("general.no_permission"));
            return true;
        }

        ItemStack item = player.getInventory().getItemInMainHand();
        if (item.getType() == Material.AIR || item.getType().isAir()) {
            player.sendMessage(MessageUtil.parse("itemedit.no_item"));
            return true;
        }

        if (args.length == 0) {
            player.sendMessage(MessageUtil.parse("itemedit.name_usage"));
            return true;
        }

        ItemMeta meta = item.getItemMeta();
        if (meta == null) return true;

        if (args.length == 1 && args[0].equalsIgnoreCase("clear")) {
            meta.displayName(null);
            meta.getPersistentDataContainer().remove(renamedKey);
            item.setItemMeta(meta);
            player.sendMessage(MessageUtil.parse("itemedit.name_cleared"));
            return true;
        }

        String input = String.join(" ", args);

        if (!player.hasPermission("undyingfeatures.itemname.advanced")) {
            String lowerInput = input.toLowerCase();
            if (lowerInput.contains("<#") || lowerInput.contains("&#") ||
                    lowerInput.contains("<gradient") || lowerInput.contains("<rainbow") ||
                    lowerInput.contains("<color:#") || lowerInput.contains("<c:#")) {

                player.sendMessage(MessageUtil.parse("itemedit.no_advanced_perms"));
                return true;
            }
        }

        String processedInput = convertLegacyToMiniMessage(input);

        Component finalName = MessageUtil.parseUserInput(processedInput)
                .append(MessageUtil.parseRaw(cachedSuffix));

        meta.displayName(finalName);
        meta.getPersistentDataContainer().set(renamedKey, PersistentDataType.BYTE, (byte) 1);
        item.setItemMeta(meta);

        player.sendMessage(MessageUtil.parse("itemedit.name_set"));
        return true;
    }

    private String convertLegacyToMiniMessage(String text) {
        if (text == null) return "";
        return text.replace("&0", "<black>")
                .replace("&1", "<dark_blue>")
                .replace("&2", "<dark_green>")
                .replace("&3", "<dark_aqua>")
                .replace("&4", "<dark_red>")
                .replace("&5", "<dark_purple>")
                .replace("&6", "<gold>")
                .replace("&7", "<gray>")
                .replace("&8", "<dark_gray>")
                .replace("&9", "<blue>")
                .replace("&a", "<green>")
                .replace("&b", "<aqua>")
                .replace("&c", "<red>")
                .replace("&d", "<light_purple>")
                .replace("&e", "<yellow>")
                .replace("&f", "<white>")
                .replace("&k", "<obfuscated>")
                .replace("&l", "<bold>")
                .replace("&m", "<strikethrough>")
                .replace("&n", "<underlined>")
                .replace("&o", "<italic>")
                .replace("&r", "<reset>");
    }
}