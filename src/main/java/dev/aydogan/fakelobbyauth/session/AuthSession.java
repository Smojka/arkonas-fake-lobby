package dev.aydogan.fakelobbyauth.session;

import java.util.UUID;

public final class AuthSession {
    private final UUID playerUuid;
    private final String username;
    private final String ip;
    private volatile AuthState state;
    private volatile String pendingToken;

    AuthSession(UUID playerUuid, String username, String ip) {
        this.playerUuid = playerUuid;
        this.username = username;
        this.ip = ip;
        this.state = AuthState.AUTH_REQUIRED;
    }

    public UUID playerUuid() {
        return playerUuid;
    }

    public String username() {
        return username;
    }

    public String ip() {
        return ip;
    }

    public AuthState state() {
        return state;
    }

    public String pendingToken() {
        return pendingToken;
    }

    public void authenticated() {
        this.state = AuthState.AUTHENTICATED;
        this.pendingToken = null;
    }

    public void awaitingApproval(String token) {
        this.state = AuthState.AWAITING_APPROVAL;
        this.pendingToken = token;
    }

    public void resetToAuthRequired() {
        this.state = AuthState.AUTH_REQUIRED;
        this.pendingToken = null;
    }
}
