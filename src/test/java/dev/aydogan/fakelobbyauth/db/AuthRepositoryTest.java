package dev.aydogan.fakelobbyauth.db;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.aydogan.fakelobbyauth.config.AuthHashAlgorithm;
import dev.aydogan.fakelobbyauth.config.PluginConfig;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class AuthRepositoryTest {
    @Test
    void createsFindsAndUpdatesAuthMeAccount() throws Exception {
        String jdbcUrl = jdbcUrl("accounts");
        createAuthMeTable(jdbcUrl);
        try (AuthRepository repository = new AuthRepository(config(jdbcUrl))) {
            repository.initializePluginTables();

            repository.createAccount("TestPlayer", new PasswordHash("$SHA$salt$hash"), "10.0.0.1");
            Optional<AuthAccount> account = repository.findByUsername("testplayer");

            assertTrue(account.isPresent());
            assertEquals("testplayer", account.get().username());
            assertEquals("TestPlayer", account.get().realName());

            repository.markLoggedIn("TestPlayer", "10.0.0.2");
            try (var connection = DriverManager.getConnection(jdbcUrl, "sa", "");
                 Statement statement = connection.createStatement();
                 ResultSet rs = statement.executeQuery("SELECT ip, isLogged FROM authme WHERE username = 'testplayer'")) {
                assertTrue(rs.next());
                assertEquals("10.0.0.2", rs.getString("ip"));
                assertEquals(1, rs.getInt("isLogged"));
            }

            repository.markLoggedOut("TestPlayer");
            try (var connection = DriverManager.getConnection(jdbcUrl, "sa", "");
                 Statement statement = connection.createStatement();
                 ResultSet rs = statement.executeQuery("SELECT isLogged FROM authme WHERE username = 'testplayer'")) {
                assertTrue(rs.next());
                assertEquals(0, rs.getInt("isLogged"));
            }
        }
    }

    @Test
    void handlesIpApprovalLifecycle() throws Exception {
        String jdbcUrl = jdbcUrl("approvals");
        createAuthMeTable(jdbcUrl);
        try (AuthRepository repository = new AuthRepository(config(jdbcUrl))) {
            repository.initializePluginTables();

            assertFalse(repository.isIpApproved("Admin", "10.0.0.9"));
            PendingApproval pending = repository.createPendingApproval(UUID.randomUUID(), "Admin", "Admin", "10.0.0.9", 300);

            assertTrue(repository.findPending(pending.token()).isPresent());
            assertTrue(repository.resolvePending(pending.token(), "APPROVED", "discord-user"));
            repository.approveIp("Admin", "10.0.0.9", "discord-user");
            assertTrue(repository.isIpApproved("admin", "10.0.0.9"));
            assertTrue(repository.findPending(pending.token()).isEmpty());
            assertFalse(repository.resolvePending(pending.token(), "APPROVED", "discord-user"));
        }
    }

    private static void createAuthMeTable(String jdbcUrl) throws Exception {
        try (var connection = DriverManager.getConnection(jdbcUrl, "sa", "");
             Statement statement = connection.createStatement()) {
            statement.executeUpdate("""
                CREATE TABLE authme (
                  id BIGINT AUTO_INCREMENT PRIMARY KEY,
                  username VARCHAR(64) NOT NULL,
                  realname VARCHAR(64) NOT NULL,
                  password VARCHAR(255) NOT NULL,
                  salt VARCHAR(255),
                  ip VARCHAR(128),
                  lastlogin BIGINT,
                  isLogged INT
                )
                """);
        }
    }

    private static String jdbcUrl(String name) {
        return "jdbc:h2:mem:" + name + UUID.randomUUID() + ";MODE=MySQL;DATABASE_TO_UPPER=false;DB_CLOSE_DELAY=-1";
    }

    private static PluginConfig config(String jdbcUrl) {
        return new PluginConfig(
            new PluginConfig.DatabaseConfig(jdbcUrl, "sa", "", 2),
            new PluginConfig.AuthMeConfig(
                "authme",
                "id",
                "username",
                "realname",
                "password",
                "salt",
                "ip",
                "lastlogin",
                "isLogged",
                AuthHashAlgorithm.SHA256,
                10_000
            ),
            new PluginConfig.LimboConfig(
                "FakeLobbyAuth",
                "lobby",
                300,
                6000,
                "minecraft:bedrock",
                new PluginConfig.SpawnConfig(0.5, 64, 0.5, 0, 0)
            ),
            new PluginConfig.DiscordConfig(false, "", "", List.of(), List.of(), 300),
            new PluginConfig.SecurityConfig(List.of("admin"), 6, false)
        );
    }
}
