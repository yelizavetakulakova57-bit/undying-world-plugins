package com.undyingworld.undyingfeatures.modules;

import com.undyingworld.undyingfeatures.UndyingFeatures;
import com.undyingworld.undyingfeatures.utils.MessageUtil;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class ItemLoreModule implements FeatureModule, CommandExecutor, TabCompleter {

    private final UndyingFeatures plugin;

    public ItemLoreModule(UndyingFeatures plugin) {
        this.plugin = plugin;
    }

    @Override
    public void onEnable() {
        if (plugin.getCommand("itemlore") != null) {
            plugin.getCommand("itemlore").setExecutor(this);
            plugin.getCommand("itemlore").setTabCompleter(this);
        }
    }

    @Override
    public void onDisable() {
    }

    @Override
    public String getModuleName() {
        return "ItemLoreModule";
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, String[] args) {
        if (!(sender instanceof Player player)) return true;

        if (!player.hasPermission("undyingfeatures.itemlore")) {
            player.sendMessage(MessageUtil.parse("general.no_permission"));
            return true;
        }

        ItemStack item = player.getInventory().getItemInMainHand();
        if (item.getType() == Material.AIR || item.getType().isAir()) {
            player.sendMessage(MessageUtil.parse("itemedit.no_item"));
            return true;
        }

        if (args.length == 0) {
            player.sendMessage(MessageUtil.parse("itemedit.lore_usage"));
            return true;
        }

        ItemMeta meta = item.getItemMeta();
        if (meta == null) return true;

        List<Component> lore = meta.hasLore() && meta.lore() != null ? meta.lore() : new ArrayList<>();
        String action = args[0].toLowerCase();

        switch (action) {
            case "clear":
                if (lore.isEmpty()) {
                    player.sendMessage(MessageUtil.parse("itemedit.lore_empty"));
                    return true;
                }
                meta.lore(null);
                item.setItemMeta(meta);
                player.sendMessage(MessageUtil.parse("itemedit.lore_cleared"));
                return true;

            case "add":
                if (args.length < 2) {
                    player.sendMessage(MessageUtil.parse("itemedit.lore_usage"));
                    return true;
                }
                String addInput = String.join(" ", Arrays.copyOfRange(args, 1, args.length));
                if (!checkAdvancedPerms(player, addInput)) return true;

                lore.add(MessageUtil.parseUserInput(convertLegacyToMiniMessage(addInput)));
                meta.lore(lore);
                item.setItemMeta(meta);
                player.sendMessage(MessageUtil.parse("itemedit.lore_added"));
                return true;

            case "set":
                if (args.length < 3) {
                    player.sendMessage(MessageUtil.parse("itemedit.lore_usage"));
                    return true;
                }
                int setLine = parseLineNumber(args[1]);
                if (setLine < 1 || setLine > lore.size()) {
                    sendInvalidLineMessage(player, lore.size());
                    return true;
                }
                String setInput = String.join(" ", Arrays.copyOfRange(args, 2, args.length));
                if (!checkAdvancedPerms(player, setInput)) return true;

                lore.set(setLine - 1, MessageUtil.parseUserInput(convertLegacyToMiniMessage(setInput)));
                meta.lore(lore);
                item.setItemMeta(meta);
                sendActionMessage(player, "itemedit.lore_set", setLine);
                return true;

            case "insert":
                if (args.length < 3) {
                    player.sendMessage(MessageUtil.parse("itemedit.lore_usage"));
                    return true;
                }
                int insertLine = parseLineNumber(args[1]);
                if (insertLine < 1 || insertLine > lore.size() + 1) {
                    sendInvalidLineMessage(player, lore.size() + 1);
                    return true;
                }
                String insertInput = String.join(" ", Arrays.copyOfRange(args, 2, args.length));
                if (!checkAdvancedPerms(player, insertInput)) return true;

                lore.add(insertLine - 1, MessageUtil.parseUserInput(convertLegacyToMiniMessage(insertInput)));
                meta.lore(lore);
                item.setItemMeta(meta);
                sendActionMessage(player, "itemedit.lore_inserted", insertLine);
                return true;

            case "remove":
                if (args.length < 2) {
                    player.sendMessage(MessageUtil.parse("itemedit.lore_usage"));
                    return true;
                }
                if (lore.isEmpty()) {
                    player.sendMessage(MessageUtil.parse("itemedit.lore_empty"));
                    return true;
                }
                int removeLine = parseLineNumber(args[1]);
                if (removeLine < 1 || removeLine > lore.size()) {
                    sendInvalidLineMessage(player, lore.size());
                    return true;
                }

                lore.remove(removeLine - 1);
                meta.lore(lore.isEmpty() ? null : lore);
                item.setItemMeta(meta);
                sendActionMessage(player, "itemedit.lore_removed", removeLine);
                return true;

            default:
                player.sendMessage(MessageUtil.parse("itemedit.lore_usage"));
                return true;
        }
    }

    @Override
    public @Nullable List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command, @NotNull String alias, @NotNull String[] args) {
        List<String> completions = new ArrayList<>();
        if (!(sender instanceof Player player)) return completions;

        if (args.length == 1) {
            List<String> subCommands = Arrays.asList("add", "set", "remove", "insert", "clear");
            for (String sub : subCommands) {
                if (sub.startsWith(args[0].toLowerCase())) {
                    completions.add(sub);
                }
            }
        } else if (args.length == 2) {
            String action = args[0].toLowerCase();
            if (action.equals("set") || action.equals("remove") || action.equals("insert")) {
                ItemStack item = player.getInventory().getItemInMainHand();
                if (item.getType() != Material.AIR && item.hasItemMeta()) {
                    List<Component> lore = item.getItemMeta().lore();
                    int maxLines = (lore != null) ? lore.size() : 0;
                    if (action.equals("insert")) maxLines++;

                    for (int i = 1; i <= maxLines; i++) {
                        String numStr = String.valueOf(i);
                        if (numStr.startsWith(args[1])) {
                            completions.add(numStr);
                        }
                    }
                }
            }
        }
        return completions;
    }

    private boolean checkAdvancedPerms(Player player, String input) {
        if (player.hasPermission("undyingfeatures.itemlore.advanced")) return true;

        String lowerInput = input.toLowerCase();
        if (lowerInput.contains("<#") || lowerInput.contains("&#") ||
                lowerInput.contains("<gradient") || lowerInput.contains("<rainbow") ||
                lowerInput.contains("<color:#") || lowerInput.contains("<c:#")) {

            player.sendMessage(MessageUtil.parse("itemedit.no_advanced_perms"));
            return false;
        }
        return true;
    }

    private int parseLineNumber(String arg) {
        try {
            return Integer.parseInt(arg);
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private void sendInvalidLineMessage(Player player, int max) {
        String raw = MessageUtil.getRawString("itemedit.lore_invalid_line").replace("<max>", String.valueOf(max));
        player.sendMessage(MessageUtil.parseRaw(raw));
    }

    private void sendActionMessage(Player player, String path, int line) {
        String raw = MessageUtil.getRawString(path).replace("<line>", String.valueOf(line));
        player.sendMessage(MessageUtil.parseRaw(raw));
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