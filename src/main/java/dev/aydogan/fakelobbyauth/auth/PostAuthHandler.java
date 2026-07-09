package dev.aydogan.fakelobbyauth.auth;

import com.velocitypowered.api.proxy.Player;

@FunctionalInterface
public interface PostAuthHandler {
    void afterAuthenticated(Player player);
}
