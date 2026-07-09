package dev.aydogan.fakelobbyauth.session;

import com.velocitypowered.api.proxy.Player;
import dev.aydogan.fakelobbyauth.db.AuthRepository;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class SessionManager {
    private final Map<UUID, AuthSession> sessions = new ConcurrentHashMap<>();

    public AuthSession getOrCreate(Player player) {
        return sessions.computeIfAbsent(player.getUniqueId(), ignored ->
            new AuthSession(player.getUniqueId(), AuthRepository.normalize(player.getUsername()), remoteIp(player)));
    }

    public Optional<AuthSession> get(UUID playerUuid) {
        return Optional.ofNullable(sessions.get(playerUuid));
    }

    public void remove(Player player) {
        sessions.remove(player.getUniqueId());
    }

    public boolean mayConnectBackend(Player player) {
        AuthSession session = sessions.get(player.getUniqueId());
        return session != null && session.state() == AuthState.AUTHENTICATED;
    }

    public static String remoteIp(Player player) {
        return player.getRemoteAddress().getAddress().getHostAddress();
    }
}
