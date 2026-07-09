package dev.aydogan.fakelobbyauth.backend;

import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ProxyServer;
import com.velocitypowered.api.proxy.server.RegisteredServer;
import dev.aydogan.fakelobbyauth.config.PluginConfig;
import dev.aydogan.fakelobbyauth.util.PlayerMessages;
import java.util.Optional;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;

public final class BackendConnector {
    private final ProxyServer server;
    private final PluginConfig config;

    public BackendConnector(ProxyServer server, PluginConfig config) {
        this.server = server;
        this.config = config;
    }

    public void connect(Player player) {
        Optional<RegisteredServer> target = server.getServer(config.limbo().targetServer());
        if (target.isEmpty()) {
            player.disconnect(Component.text("Hedef sunucu bulunamadi: " + config.limbo().targetServer(), NamedTextColor.RED));
            return;
        }
        PlayerMessages.info(player, "Sunucuya aktariliyorsun...");
        player.createConnectionRequest(target.get()).connect().thenAccept(result -> {
            if (!result.isSuccessful()) {
                player.disconnect(Component.text("Hedef sunucuya baglanilamadi.", NamedTextColor.RED));
            }
        });
    }
}
