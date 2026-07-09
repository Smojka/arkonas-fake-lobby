package dev.aydogan.fakelobbyauth.util;

import com.velocitypowered.api.command.CommandSource;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;

public final class PlayerMessages {
    private PlayerMessages() {}

    public static void info(CommandSource source, String message) {
        source.sendMessage(Component.text(message, NamedTextColor.AQUA));
    }

    public static void success(CommandSource source, String message) {
        source.sendMessage(Component.text(message, NamedTextColor.GREEN));
    }

    public static void error(CommandSource source, String message) {
        source.sendMessage(Component.text(message, NamedTextColor.RED));
    }
}
