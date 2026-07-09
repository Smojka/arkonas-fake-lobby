package dev.aydogan.fakelobbyauth.auth;

import com.velocitypowered.api.command.SimpleCommand;
import dev.aydogan.fakelobbyauth.config.PluginConfig;
import dev.aydogan.fakelobbyauth.util.PlayerMessages;

public final class AdminCommand implements SimpleCommand {
    private final PluginConfig config;

    public AdminCommand(PluginConfig config) {
        this.config = config;
    }

    @Override
    public void execute(Invocation invocation) {
        PlayerMessages.info(invocation.source(), "FakeLobbyAuth aktif. Target: " + config.limbo().targetServer()
            + ", Discord: " + (config.discord().enabled() ? "enabled" : "disabled")
            + ", Protected players: " + config.security().protectedPlayers().size());
    }

    @Override
    public boolean hasPermission(Invocation invocation) {
        return invocation.source().hasPermission("fakelobbyauth.admin");
    }
}
