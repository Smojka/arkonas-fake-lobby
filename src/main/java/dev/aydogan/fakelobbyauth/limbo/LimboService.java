package dev.aydogan.fakelobbyauth.limbo;

import com.velocitypowered.api.command.Command;
import com.velocitypowered.api.command.CommandMeta;
import com.velocitypowered.api.command.CommandManager;
import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.plugin.PluginContainer;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ProxyServer;
import dev.aydogan.fakelobbyauth.auth.AuthWorkflow;
import dev.aydogan.fakelobbyauth.config.PluginConfig;
import dev.aydogan.fakelobbyauth.session.SessionManager;
import java.util.List;
import net.elytrium.limboapi.api.Limbo;
import net.elytrium.limboapi.api.LimboFactory;
import net.elytrium.limboapi.api.chunk.Dimension;
import net.elytrium.limboapi.api.chunk.VirtualBlock;
import net.elytrium.limboapi.api.chunk.VirtualWorld;
import net.elytrium.limboapi.api.command.LimboCommandMeta;
import net.elytrium.limboapi.api.event.LoginLimboRegisterEvent;
import net.elytrium.limboapi.api.player.GameMode;

public final class LimboService implements LimboGateway, AutoCloseable {
    private final PluginConfig config;
    private final AuthWorkflow workflow;
    private final SessionManager sessions;
    private final LimboFactory factory;
    private final Limbo limbo;

    public LimboService(
        ProxyServer server,
        PluginConfig config,
        AuthWorkflow workflow,
        SessionManager sessions,
        Command loginCommand,
        Command registerCommand,
        Command logoutCommand
    ) {
        this.config = config;
        this.workflow = workflow;
        this.sessions = sessions;
        this.factory = (LimboFactory) server.getPluginManager()
            .getPlugin("limboapi")
            .flatMap(PluginContainer::getInstance)
            .orElseThrow(() -> new IllegalStateException("LimboAPI plugin is required"));

        VirtualWorld world = createWorld();
        this.limbo = factory.createLimbo(world)
            .setName(config.limbo().name())
            .setReadTimeout(config.limbo().readTimeoutSeconds())
            .setWorldTime(config.limbo().worldTime())
            .setGameMode(GameMode.ADVENTURE)
            .setShouldRespawn(true)
            .setShouldRejoin(true)
            .registerCommand(new LimboCommandMeta(List.of("login", "l")), loginCommand)
            .registerCommand(new LimboCommandMeta(List.of("register", "reg")), registerCommand)
            .registerCommand(new LimboCommandMeta(List.of("logout")), logoutCommand);
    }

    @Subscribe
    public void onLoginLimboRegister(LoginLimboRegisterEvent event) {
        if (!sessions.mayConnectBackend(event.getPlayer())) {
            event.addOnJoinCallback(() -> sendToLimbo(event.getPlayer()));
        }
    }

    @Override
    public void sendToLimbo(Player player) {
        sessions.getOrCreate(player);
        limbo.spawnPlayer(player, new AuthLimboSessionHandler(workflow, player));
    }

    private VirtualWorld createWorld() {
        PluginConfig.SpawnConfig spawn = config.limbo().spawn();
        VirtualWorld world = factory.createVirtualWorld(Dimension.OVERWORLD, spawn.x(), spawn.y(), spawn.z(), spawn.yaw(), spawn.pitch());
        VirtualBlock floor = factory.createSimpleBlock(config.limbo().floorBlock());
        int floorY = (int) Math.floor(spawn.y()) - 1;
        for (int x = -4; x <= 4; x++) {
            for (int z = -4; z <= 4; z++) {
                world.setBlock(x, floorY, z, floor);
            }
        }
        world.fillSkyLight(15);
        world.fillBlockLight(15);
        return world;
    }

    public void registerProxyCommands(CommandManager commandManager, Object plugin, Command login, Command register, Command logout) {
        CommandMeta loginMeta = commandManager.metaBuilder("login").aliases("l").plugin(plugin).build();
        CommandMeta registerMeta = commandManager.metaBuilder("register").aliases("reg").plugin(plugin).build();
        CommandMeta logoutMeta = commandManager.metaBuilder("logout").plugin(plugin).build();
        commandManager.register(loginMeta, login);
        commandManager.register(registerMeta, register);
        commandManager.register(logoutMeta, logout);
    }

    @Override
    public void close() {
        limbo.dispose();
    }
}
