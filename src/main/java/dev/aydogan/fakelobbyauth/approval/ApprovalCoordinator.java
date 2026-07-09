package dev.aydogan.fakelobbyauth.approval;

import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ProxyServer;
import dev.aydogan.fakelobbyauth.backend.BackendConnector;
import dev.aydogan.fakelobbyauth.config.PluginConfig;
import dev.aydogan.fakelobbyauth.db.AuthRepository;
import dev.aydogan.fakelobbyauth.db.PendingApproval;
import dev.aydogan.fakelobbyauth.discord.DiscordApprovalBot;
import dev.aydogan.fakelobbyauth.session.AuthSession;
import dev.aydogan.fakelobbyauth.session.SessionManager;
import dev.aydogan.fakelobbyauth.util.MainThread;
import dev.aydogan.fakelobbyauth.util.PlayerMessages;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;

public final class ApprovalCoordinator {
    private final PluginConfig config;
    private final AuthRepository repository;
    private final SessionManager sessions;
    private final BackendConnector backendConnector;
    private final ProxyServer server;
    private final Object plugin;
    private final ExecutorService dbExecutor;
    private final MainThread mainThread;
    private DiscordApprovalBot discord;

    public ApprovalCoordinator(
        PluginConfig config,
        AuthRepository repository,
        SessionManager sessions,
        BackendConnector backendConnector,
        ProxyServer server,
        Object plugin,
        ExecutorService dbExecutor,
        MainThread mainThread
    ) {
        this.config = config;
        this.repository = repository;
        this.sessions = sessions;
        this.backendConnector = backendConnector;
        this.server = server;
        this.plugin = plugin;
        this.dbExecutor = dbExecutor;
        this.mainThread = mainThread;
    }

    public void setDiscord(DiscordApprovalBot discord) {
        this.discord = discord;
    }

    public void afterAuthenticated(Player player) {
        String username = player.getUsername().toLowerCase(Locale.ROOT);
        AuthSession session = sessions.getOrCreate(player);
        if (!config.security().protectedPlayers().contains(username)) {
            backendConnector.connect(player);
            return;
        }
        dbExecutor.execute(() -> {
            try {
                if (repository.isIpApproved(username, session.ip())) {
                    mainThread.execute(() -> backendConnector.connect(player));
                    return;
                }
                PendingApproval pending = repository.createPendingApproval(
                    player.getUniqueId(),
                    username,
                    player.getUsername(),
                    session.ip(),
                    config.discord().approvalTimeoutSeconds()
                );
                session.awaitingApproval(pending.token());
                mainThread.execute(() -> PlayerMessages.info(player,
                    "Yeni IP icin Discord onayi bekleniyor. Onay gelmeden sunucuya aktarilmayacaksin."));

                if (discord == null || !discord.isEnabled()) {
                    failClosed(player, pending.token(), "Discord onayi devre disi veya baslatilamadi.");
                    return;
                }

                discord.sendApproval(pending).whenComplete((ignored, error) -> {
                    if (error != null) {
                        failClosed(player, pending.token(), "Discord bildirimi gonderilemedi.");
                        return;
                    }
                    scheduleTimeout(pending);
                });
            } catch (SQLException e) {
                mainThread.execute(() -> player.disconnect(Component.text("IP onay kontrolu basarisiz.", NamedTextColor.RED)));
            }
        });
    }

    public void approve(String token, String actor) {
        dbExecutor.execute(() -> {
            try {
                Optional<PendingApproval> pending = repository.findPending(token);
                if (pending.isEmpty()) {
                    return;
                }
                PendingApproval approval = pending.get();
                if (approval.expiresAt() < Instant.now().toEpochMilli()) {
                    if (repository.resolvePending(token, "TIMEOUT", "system")) {
                        repository.recordAudit(approval.username(), approval.ip(), "TIMED_OUT_APPROVAL", "system");
                    }
                    return;
                }
                if (!repository.resolvePending(token, "APPROVED", actor)) {
                    return;
                }
                repository.approveIp(approval.username(), approval.ip(), actor);
                mainThread.execute(() -> server.getPlayer(approval.playerUuid()).ifPresent(player -> {
                    AuthSession session = sessions.getOrCreate(player);
                    if (token.equals(session.pendingToken())) {
                        session.authenticated();
                        PlayerMessages.success(player, "Discord IP onayi alindi.");
                        backendConnector.connect(player);
                    }
                }));
            } catch (SQLException ignored) {
                // Discord interaction has already been acknowledged; audit can be inspected in logs if needed.
            }
        });
    }

    public void reject(String token, String actor) {
        dbExecutor.execute(() -> {
            try {
                Optional<PendingApproval> pending = repository.findPending(token);
                if (pending.isEmpty() || !repository.resolvePending(token, "REJECTED", actor)) {
                    return;
                }
                PendingApproval approval = pending.get();
                repository.recordAudit(approval.username(), approval.ip(), "REJECTED_APPROVAL", actor);
                mainThread.execute(() -> server.getPlayer(approval.playerUuid()).ifPresent(player ->
                    player.disconnect(Component.text("Yeni IP girisi Discord tarafindan reddedildi.", NamedTextColor.RED))));
            } catch (SQLException ignored) {
                // Keep fail-closed behavior for the player; the pending request remains unresolved if DB fails.
            }
        });
    }

    private void failClosed(Player player, String token, String message) {
        dbExecutor.execute(() -> {
            try {
                Optional<PendingApproval> pending = repository.findPending(token);
                if (repository.resolvePending(token, "FAILED", "system") && pending.isPresent()) {
                    repository.recordAudit(pending.get().username(), pending.get().ip(), "FAILED_APPROVAL", "system");
                }
            } catch (SQLException ignored) {
                // The player is still disconnected below; unresolved rows are safe because they stay non-approved.
            }
            mainThread.execute(() -> player.disconnect(Component.text(message, NamedTextColor.RED)));
        });
    }

    private void scheduleTimeout(PendingApproval pending) {
        server.getScheduler().buildTask(plugin, () -> dbExecutor.execute(() -> {
            try {
                if (repository.resolvePending(pending.token(), "TIMEOUT", "system")) {
                    repository.recordAudit(pending.username(), pending.ip(), "TIMED_OUT_APPROVAL", "system");
                    mainThread.execute(() -> server.getPlayer(pending.playerUuid()).ifPresent(player -> {
                        AuthSession session = sessions.getOrCreate(player);
                        if (pending.token().equals(session.pendingToken())) {
                            player.disconnect(Component.text("Discord IP onayi zaman asimina ugradi.", NamedTextColor.RED));
                        }
                    }));
                }
            } catch (SQLException ignored) {
                // No approval is written, so backend access remains blocked.
            }
        })).delay(Duration.ofSeconds(config.discord().approvalTimeoutSeconds()).toMillis(), TimeUnit.MILLISECONDS).schedule();
    }
}
