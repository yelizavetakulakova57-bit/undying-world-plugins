package com.undyingworld.undyingfeatures.utils;

import com.undyingworld.undyingfeatures.UndyingFeatures;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.kyori.adventure.text.minimessage.tag.standard.StandardTags;

public class MessageUtil {

    private static final MiniMessage MINI_MESSAGE = MiniMessage.miniMessage();

    // Урезанный набор тегов для текста, вводимого игроками (названия/лор предметов).
    // Без <click>/<hover>/<insertion>/<nbt> и т.д. — иначе игрок без всяких прав мог бы
    // вписать в название предмета кликабельную команду и заставить того, кто откроет
    // инвентарь/наведется на предмет, выполнить произвольную команду от своего имени.
    private static final MiniMessage USER_INPUT_MINI_MESSAGE = MiniMessage.builder()
            .tags(TagResolver.resolver(
                    StandardTags.color(),
                    StandardTags.decorations(),
                    StandardTags.gradient(),
                    StandardTags.rainbow(),
                    StandardTags.reset()
            ))
            .build();

    public static Component parse(String path) {
        UndyingFeatures plugin = UndyingFeatures.getInstance();
        String prefix = plugin.getConfigManager().getConfig("messages.yml").getString("prefix", "");
        String rawMessage = plugin.getConfigManager().getConfig("messages.yml").getString(path, "");

        if (rawMessage.isEmpty()) {
            return Component.empty();
        }

        String fullMessage = rawMessage.replace("<prefix>", prefix);
        return MINI_MESSAGE.deserialize(fullMessage);
    }

    public static Component parseRaw(String rawMessage) {
        if (rawMessage == null || rawMessage.isEmpty()) {
            return Component.empty();
        }
        UndyingFeatures plugin = UndyingFeatures.getInstance();
        String prefix = plugin.getConfigManager().getConfig("messages.yml").getString("prefix", "");
        String fullMessage = rawMessage.replace("<prefix>", prefix);
        return MINI_MESSAGE.deserialize(fullMessage);
    }

    /**
     * Используется вместо parseRaw для текста, который вводит сам игрок
     * (названия/лор предметов и т.п.) — не поддерживает <click>/<hover>/<nbt>
     * и другие потенциально опасные теги, только цвет/градиент/rainbow/декорации.
     */
    public static Component parseUserInput(String rawMessage) {
        if (rawMessage == null || rawMessage.isEmpty()) {
            return Component.empty();
        }
        return USER_INPUT_MINI_MESSAGE.deserialize(rawMessage);
    }

    public static String getRawString(String path) {
        return UndyingFeatures.getInstance().getConfigManager().getConfig("messages.yml").getString(path, "");
    }
}