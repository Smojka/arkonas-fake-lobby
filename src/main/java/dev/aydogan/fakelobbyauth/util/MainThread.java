package dev.aydogan.fakelobbyauth.util;

import com.velocitypowered.api.proxy.ProxyServer;

public final class MainThread {
    private final ProxyServer server;
    private final Object plugin;

    public MainThread(ProxyServer server, Object plugin) {
        this.server = server;
        this.plugin = plugin;
    }

    public void execute(Runnable runnable) {
        server.getScheduler().buildTask(plugin, runnable).schedule();
    }
}
