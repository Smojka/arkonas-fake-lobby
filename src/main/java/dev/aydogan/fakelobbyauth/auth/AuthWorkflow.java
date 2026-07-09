package dev.aydogan.fakelobbyauth.auth;

import com.velocitypowered.api.proxy.Player;
import dev.aydogan.fakelobbyauth.config.PluginConfig;
import dev.aydogan.fakelobbyauth.db.AuthAccount;
import dev.aydogan.fakelobbyauth.db.AuthRepository;
import dev.aydogan.fakelobbyauth.db.PasswordHash;
import dev.aydogan.fakelobbyauth.limbo.LimboGateway;
import dev.aydogan.fakelobbyauth.session.AuthSession;
import dev.aydogan.fakelobbyauth.session.SessionManager;
import dev.aydogan.fakelobbyauth.util.MainThread;
import dev.aydogan.fakelobbyauth.util.PlayerMessages;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;

public final class AuthWorkflow {
    private final PluginConfig config;
    private final AuthRepository repository;
    private final PasswordHasher passwordHasher;
    private final SessionManager sessions;
    private final ExecutorService dbExecutor;
    private final MainThread mainThread;
    private volatile PostAuthHandler postAuthHandler = player -> {};
    private volatile LimboGateway limboGateway = player -> {};

    public AuthWorkflow(
        PluginConfig config,
        AuthRepository repository,
        PasswordHasher passwordHasher,
        SessionManager sessions,
        ExecutorService dbExecutor,
        MainThread mainThread
    ) {
        this.config = config;
        this.repository = repository;
        this.passwordHasher = passwordHasher;
        this.sessions = sessions;
        this.dbExecutor = dbExecutor;
        this.mainThread = mainThread;
    }

    public void setPostAuthHandler(PostAuthHandler postAuthHandler) {
        this.postAuthHandler = postAuthHandler;
    }

    public void setLimboGateway(LimboGateway limboGateway) {
        this.limboGateway = limboGateway;
    }

    public void handleCommand(Player player, String alias, String[] args) {
        switch (alias.toLowerCase(Locale.ROOT)) {
            case "login", "l" -> login(player, args);
            case "register", "reg" -> register(player, args);
            case "logout" -> logout(player);
            default -> PlayerMessages.error(player, "Bilinmeyen auth komutu.");
        }
    }

    public void login(Player player, String[] args) {
        if (args.length != 1) {
            PlayerMessages.error(player, "Kullanim: /login <sifre>");
            return;
        }
        PlayerMessages.info(player, "Giris kontrol ediliyor...");
        dbExecutor.execute(() -> {
            try {
                AuthAccount account = repository.findByUsername(player.getUsername()).orElse(null);
                if (account == null) {
                    fail(player, "Kayit bulunamadi. /register <sifre> <sifre>");
                    return;
                }
                if (!passwordHasher.verify(args[0], account)) {
                    fail(player, "Sifre hatali.");
                    return;
                }
                repository.markLoggedIn(account.username(), SessionManager.remoteIp(player));
                AuthSession session = sessions.getOrCreate(player);
                session.authenticated();
                success(player, "Giris basarili.");
                mainThread.execute(() -> postAuthHandler.afterAuthenticated(player));
            } catch (SQLException e) {
                fail(player, "Veritabani hatasi nedeniyle giris yapilamadi.");
            }
        });
    }

    public void register(Player player, String[] args) {
        if (args.length != 2) {
            PlayerMessages.error(player, "Kullanim: /register <sifre> <sifre>");
            return;
        }
        if (!args[0].equals(args[1])) {
            PlayerMessages.error(player, "Sifreler ayni degil.");
            return;
        }
        if (args[0].length() < config.security().minPasswordLength()) {
            PlayerMessages.error(player, "Sifre en az " + config.security().minPasswordLength() + " karakter olmali.");
            return;
        }
        PlayerMessages.info(player, "Kayit olusturuluyor...");
        dbExecutor.execute(() -> {
            try {
                if (repository.findByUsername(player.getUsername()).isPresent()) {
                    fail(player, "Bu isim zaten kayitli. /login <sifre>");
                    return;
                }
                PasswordHash hash = passwordHasher.hash(args[0], player.getUsername());
                repository.createAccount(player.getUsername(), hash, SessionManager.remoteIp(player));
                AuthSession session = sessions.getOrCreate(player);
                session.authenticated();
                success(player, "Kayit basarili.");
                mainThread.execute(() -> postAuthHandler.afterAuthenticated(player));
            } catch (SQLException e) {
                fail(player, "Veritabani hatasi nedeniyle kayit tamamlanamadi.");
            }
        });
    }

    public void logout(Player player) {
        dbExecutor.execute(() -> {
            try {
                repository.markLoggedOut(player.getUsername());
            } catch (SQLException ignored) {
                // Logout should still drop the proxy-side session if the DB update fails.
            }
            AuthSession session = sessions.getOrCreate(player);
            session.resetToAuthRequired();
            mainThread.execute(() -> {
                if (config.security().disconnectOnLogout()) {
                    player.disconnect(Component.text("Cikis yapildi.", NamedTextColor.YELLOW));
                } else {
                    PlayerMessages.info(player, "Cikis yapildi. Tekrar giris yapmalisin.");
                    limboGateway.sendToLimbo(player);
                }
            });
        });
    }

    public void sendUsage(Player player) {
        dbExecutor.execute(() -> {
            try {
                boolean registered = repository.findByUsername(player.getUsername()).isPresent();
                mainThread.execute(() -> {
                    if (registered) {
                        PlayerMessages.info(player, "Giris yapmak icin /login <sifre>");
                    } else {
                        PlayerMessages.info(player, "Kayit olmak icin /register <sifre> <sifre>");
                    }
                });
            } catch (SQLException e) {
                fail(player, "Auth veritabani su an kullanilamiyor.");
            }
        });
    }

    private void fail(Player player, String message) {
        mainThread.execute(() -> PlayerMessages.error(player, message));
    }

    private void success(Player player, String message) {
        mainThread.execute(() -> PlayerMessages.success(player, message));
    }

    public static String[] parseCommandArgs(String rawCommandLine) {
        String normalized = rawCommandLine.startsWith("/") ? rawCommandLine.substring(1) : rawCommandLine;
        String[] parts = normalized.trim().split("\\s+");
        return parts.length <= 1 ? new String[0] : Arrays.copyOfRange(parts, 1, parts.length);
    }

    public static String parseCommandAlias(String rawCommandLine) {
        String normalized = rawCommandLine.startsWith("/") ? rawCommandLine.substring(1) : rawCommandLine;
        int space = normalized.indexOf(' ');
        return space == -1 ? normalized : normalized.substring(0, space);
    }
}
