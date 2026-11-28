package com.undyingworld.undyingfeatures.modules;

import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public class UndyingFeaturesExpansion extends PlaceholderExpansion {

    private final NickModule nickModule;
    private final LegacyComponentSerializer legacySerializer;

    public UndyingFeaturesExpansion(NickModule nickModule) {
        this.nickModule = nickModule;
        this.legacySerializer = LegacyComponentSerializer.builder()
                .character(LegacyComponentSerializer.SECTION_CHAR)
                .hexColors()
                .useUnusualXRepeatedCharacterHexFormat()
                .build();
    }

    @Override
    public @NotNull String getIdentifier() {
        return "undyingfeatures";
    }

    @Override
    public @NotNull String getAuthor() {
        return "UndyingWorld";
    }

    @Override
    public @NotNull String getVersion() {
        return "1.0.0";
    }

    @Override
    public boolean persist() {
        return true;
    }

    @Override
    public @Nullable String onRequest(OfflinePlayer player, @NotNull String params) {
        if (player == null) return "";

        if (params.equalsIgnoreCase("nick")) {
            String playerName = player.getName() != null ? player.getName() : "";
            Player onlinePlayer = player.getPlayer();

            if (onlinePlayer == null || !onlinePlayer.hasPermission("undyingfeatures.unick")) {
                return playerName;
            }

            String format = nickModule.getActiveNickFormat(player.getUniqueId());

            if (format == null || format.isEmpty() || format.equals("reset")) {
                return playerName;
            }

            String parsedFormat = format.replace("%player%", playerName);
            Component component = MiniMessage.miniMessage().deserialize(parsedFormat);

            return legacySerializer.serialize(component);
        }
        return null;
    }
}