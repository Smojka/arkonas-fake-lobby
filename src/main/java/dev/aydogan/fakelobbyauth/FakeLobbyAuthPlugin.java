package dev.aydogan.fakelobbyauth;

import com.google.inject.Inject;
import com.velocitypowered.api.command.Command;
import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.connection.DisconnectEvent;
import com.velocitypowered.api.event.player.ServerPreConnectEvent;
import com.velocitypowered.api.event.proxy.ProxyInitializeEvent;
import com.velocitypowered.api.event.proxy.ProxyShutdownEvent;
import com.velocitypowered.api.plugin.Dependency;
import com.velocitypowered.api.plugin.Plugin;
import com.velocitypowered.api.plugin.annotation.DataDirectory;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ProxyServer;
import dev.aydogan.fakelobbyauth.approval.ApprovalCoordinator;
import dev.aydogan.fakelobbyauth.auth.AdminCommand;
import dev.aydogan.fakelobbyauth.auth.AuthCommand;
import dev.aydogan.fakelobbyauth.auth.AuthWorkflow;
import dev.aydogan.fakelobbyauth.auth.PasswordHasher;
import dev.aydogan.fakelobbyauth.backend.BackendConnector;
import dev.aydogan.fakelobbyauth.config.PluginConfig;
import dev.aydogan.fakelobbyauth.db.AuthRepository;
import dev.aydogan.fakelobbyauth.discord.DiscordApprovalBot;
import dev.aydogan.fakelobbyauth.limbo.LimboService;
import dev.aydogan.fakelobbyauth.session.SessionManager;
import dev.aydogan.fakelobbyauth.util.MainThread;
import dev.aydogan.fakelobbyauth.util.PlayerMessages;
import java.nio.file.Path;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.slf4j.Logger;

@Plugin(
    id = "fakelobbyauth",
    name = "FakeLobbyAuth",
    version = "0.1.0",
    description = "Proxy-side AuthMe fake lobby login/register with Discord IP approval",
    authors = {"aydogan"},
    dependencies = {@Dependency(id = "limboapi")}
)
public final class FakeLobbyAuthPlugin {
    private final ProxyServer server;
    private final Logger logger;
    private final Path dataDirectory;

    private ExecutorService dbExecutor;
    private AuthRepository repository;
    private DiscordApprovalBot discord;
    private LimboService limboService;
    private SessionManager sessions;

    @Inject
    public FakeLobbyAuthPlugin(ProxyServer server, Logger logger, @DataDirectory Path dataDirectory) {
        this.server = server;
        this.logger = logger;
        this.dataDirectory = dataDirectory;
    }

    @Subscribe
    public void onProxyInitialize(ProxyInitializeEvent event) {
        try {
            PluginConfig config = PluginConfig.load(dataDirectory);
            this.dbExecutor = Executors.newFixedThreadPool(Math.max(2, config.database().poolSize()));
            this.repository = new AuthRepository(config);
            this.repository.initializePluginTables();
            this.sessions = new SessionManager();

            MainThread mainThread = new MainThread(server, this);
            PasswordHasher passwordHasher = new PasswordHasher(config.authme());
            AuthWorkflow workflow = new AuthWorkflow(config, repository, passwordHasher, sessions, dbExecutor, mainThread);
            Command loginCommand = new AuthCommand(workflow);
            Command registerCommand = new AuthCommand(workflow);
            Command logoutCommand = new AuthCommand(workflow);

            this.limboService = new LimboService(server, config, workflow, sessions, loginCommand, registerCommand, logoutCommand);
            workflow.setLimboGateway(limboService);
            limboService.registerProxyCommands(server.getCommandManager(), this, loginCommand, registerCommand, logoutCommand);

            BackendConnector backendConnector = new BackendConnector(server, config);
            ApprovalCoordinator approvals = new ApprovalCoordinator(config, repository, sessions, backendConnector, server, this, dbExecutor, mainThread);
            this.discord = new DiscordApprovalBot(config.discord(), approvals);
            approvals.setDiscord(discord);
            discord.start();
            workflow.setPostAuthHandler(approvals::afterAuthenticated);

            server.getCommandManager().register(
                server.getCommandManager().metaBuilder("fakelobbyauth").aliases("flauth").plugin(this).build(),
                new AdminCommand(config)
            );
            server.getEventManager().register(this, limboService);
            logger.info("FakeLobbyAuth initialized. Target backend: {}", config.limbo().targetServer());
        } catch (Exception e) {
            logger.error("FakeLobbyAuth failed to initialize. The plugin will fail closed.", e);
            server.shutdown(Component.text("FakeLobbyAuth configuration failed: " + e.getMessage(), NamedTextColor.RED));
        }
    }

    @Subscribe
    public void onServerPreConnect(ServerPreConnectEvent event) {
        Player player = event.getPlayer();
        if (sessions == null) {
            event.setResult(ServerPreConnectEvent.ServerResult.denied());
            player.disconnect(Component.text("Auth sistemi hazir degil.", NamedTextColor.RED));
            return;
        }
        if (sessions.mayConnectBackend(player)) {
            return;
        }
        event.setResult(ServerPreConnectEvent.ServerResult.denied());
        if (limboService != null) {
            limboService.sendToLimbo(player);
        }
        PlayerMessages.error(player, "Once giris yapman gerekiyor.");
    }

    @Subscribe
    public void onDisconnect(DisconnectEvent event) {
        if (sessions != null) {
            sessions.remove(event.getPlayer());
        }
    }

    @Subscribe
    public void onProxyShutdown(ProxyShutdownEvent event) {
        if (discord != null) {
            discord.close();
        }
        if (limboService != null) {
            limboService.close();
        }
        if (repository != null) {
            repository.close();
        }
        if (dbExecutor != null) {
            dbExecutor.shutdownNow();
        }
    }
}
