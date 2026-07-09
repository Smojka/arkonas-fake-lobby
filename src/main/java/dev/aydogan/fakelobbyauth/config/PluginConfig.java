package dev.aydogan.fakelobbyauth.config;

import java.io.IOException;
import java.io.InputStream;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;
import org.yaml.snakeyaml.LoaderOptions;

public record PluginConfig(
    DatabaseConfig database,
    AuthMeConfig authme,
    LimboConfig limbo,
    DiscordConfig discord,
    SecurityConfig security
) {
    private static final String CONFIG_FILE = "config.yml";

    public static PluginConfig load(Path dataDirectory) throws IOException {
        Files.createDirectories(dataDirectory);
        Path configPath = dataDirectory.resolve(CONFIG_FILE);
        if (Files.notExists(configPath)) {
            try (InputStream input = PluginConfig.class.getResourceAsStream("/config.example.yml")) {
                if (input == null) {
                    throw new IOException("Missing embedded config.example.yml");
                }
                Files.copy(input, configPath);
            }
        }

        Yaml yaml = new Yaml(new SafeConstructor(new LoaderOptions()));
        try (Reader reader = Files.newBufferedReader(configPath)) {
            Object loaded = yaml.load(reader);
            if (!(loaded instanceof Map<?, ?> root)) {
                throw new IllegalArgumentException("config.yml must contain a YAML object");
            }
            return from(root).validated();
        }
    }

    @SuppressWarnings("unchecked")
    static PluginConfig from(Map<?, ?> root) {
        Map<String, Object> database = section(root, "database");
        Map<String, Object> authme = section(root, "authme");
        Map<String, Object> limbo = section(root, "limbo");
        Map<String, Object> discord = section(root, "discord");
        Map<String, Object> security = section(root, "security");
        Map<String, Object> spawn = section(limbo, "spawn");

        return new PluginConfig(
            new DatabaseConfig(
                string(database, "jdbcUrl", ""),
                string(database, "username", ""),
                string(database, "password", ""),
                integer(database, "poolSize", 5)
            ),
            new AuthMeConfig(
                string(authme, "table", "authme"),
                string(authme, "idColumn", "id"),
                string(authme, "usernameColumn", "username"),
                string(authme, "realNameColumn", "realname"),
                string(authme, "passwordColumn", "password"),
                string(authme, "saltColumn", ""),
                string(authme, "ipColumn", "ip"),
                string(authme, "lastLoginColumn", "lastlogin"),
                string(authme, "loggedColumn", "isLogged"),
                AuthHashAlgorithm.parse(string(authme, "passwordHash", "SHA256")),
                integer(authme, "pbkdf2Rounds", 10_000)
            ),
            new LimboConfig(
                string(limbo, "name", "FakeLobbyAuth"),
                string(limbo, "targetServer", "lobby"),
                integer(limbo, "readTimeoutSeconds", 300),
                longValue(limbo, "worldTime", 6000L),
                string(limbo, "floorBlock", "minecraft:bedrock"),
                new SpawnConfig(
                    doubleValue(spawn, "x", 0.5),
                    doubleValue(spawn, "y", 64.0),
                    doubleValue(spawn, "z", 0.5),
                    floatValue(spawn, "yaw", 0.0f),
                    floatValue(spawn, "pitch", 0.0f)
                )
            ),
            new DiscordConfig(
                bool(discord, "enabled", false),
                string(discord, "botToken", ""),
                string(discord, "channelId", ""),
                stringList(discord, "allowedUserIds"),
                stringList(discord, "allowedRoleIds"),
                integer(discord, "approvalTimeoutSeconds", 300)
            ),
            new SecurityConfig(
                lowerList(security, "protectedPlayers"),
                integer(security, "minPasswordLength", 6),
                bool(security, "disconnectOnLogout", false)
            )
        );
    }

    private PluginConfig validated() {
        require(!database.jdbcUrl().isBlank(), "database.jdbcUrl is required");
        require(!database.username().isBlank(), "database.username is required");
        require(database.poolSize() >= 1, "database.poolSize must be at least 1");
        require(!authme.table().isBlank(), "authme.table is required");
        require(!authme.usernameColumn().isBlank(), "authme.usernameColumn is required");
        require(!authme.realNameColumn().isBlank(), "authme.realNameColumn is required");
        require(!authme.passwordColumn().isBlank(), "authme.passwordColumn is required");
        require(!authme.ipColumn().isBlank(), "authme.ipColumn is required");
        require(!authme.lastLoginColumn().isBlank(), "authme.lastLoginColumn is required");
        require(!authme.loggedColumn().isBlank(), "authme.loggedColumn is required");
        require(authme.pbkdf2Rounds() >= 1_000, "authme.pbkdf2Rounds must be at least 1000");
        if (authme.passwordHash().name().startsWith("SALTED")) {
            require(!authme.saltColumn().isBlank(), "authme.saltColumn is required for " + authme.passwordHash());
        }
        require(!limbo.targetServer().isBlank(), "limbo.targetServer is required");
        if (discord.enabled()) {
            require(!discord.botToken().isBlank(), "discord.botToken is required when Discord is enabled");
            require(!discord.channelId().isBlank(), "discord.channelId is required when Discord is enabled");
            require(!discord.allowedUserIds().isEmpty() || !discord.allowedRoleIds().isEmpty(),
                "At least one Discord allowed user or role id is required");
        }
        require(security.minPasswordLength() >= 1, "security.minPasswordLength must be positive");
        return this;
    }

    private static Map<String, Object> section(Map<?, ?> map, String key) {
        Object value = map.get(key);
        if (value == null) {
            return Map.of();
        }
        if (!(value instanceof Map<?, ?> nested)) {
            throw new IllegalArgumentException(key + " must be a YAML object");
        }
        return (Map<String, Object>) nested;
    }

    private static String string(Map<String, Object> map, String key, String fallback) {
        Object value = map.get(key);
        return value == null ? fallback : Objects.toString(value);
    }

    private static int integer(Map<String, Object> map, String key, int fallback) {
        Object value = map.get(key);
        return value instanceof Number number ? number.intValue()
            : value == null ? fallback : Integer.parseInt(value.toString());
    }

    private static long longValue(Map<String, Object> map, String key, long fallback) {
        Object value = map.get(key);
        return value instanceof Number number ? number.longValue()
            : value == null ? fallback : Long.parseLong(value.toString());
    }

    private static double doubleValue(Map<String, Object> map, String key, double fallback) {
        Object value = map.get(key);
        return value instanceof Number number ? number.doubleValue()
            : value == null ? fallback : Double.parseDouble(value.toString());
    }

    private static float floatValue(Map<String, Object> map, String key, float fallback) {
        Object value = map.get(key);
        return value instanceof Number number ? number.floatValue()
            : value == null ? fallback : Float.parseFloat(value.toString());
    }

    private static boolean bool(Map<String, Object> map, String key, boolean fallback) {
        Object value = map.get(key);
        return value instanceof Boolean flag ? flag
            : value == null ? fallback : Boolean.parseBoolean(value.toString());
    }

    private static List<String> stringList(Map<String, Object> map, String key) {
        Object value = map.get(key);
        if (!(value instanceof Iterable<?> iterable)) {
            return List.of();
        }
        List<String> result = new ArrayList<>();
        for (Object item : iterable) {
            result.add(Objects.toString(item));
        }
        return List.copyOf(result);
    }

    private static List<String> lowerList(Map<String, Object> map, String key) {
        return stringList(map, key).stream()
            .map(value -> value.toLowerCase(java.util.Locale.ROOT))
            .toList();
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new IllegalArgumentException(message);
        }
    }

    public record DatabaseConfig(String jdbcUrl, String username, String password, int poolSize) {}

    public record AuthMeConfig(
        String table,
        String idColumn,
        String usernameColumn,
        String realNameColumn,
        String passwordColumn,
        String saltColumn,
        String ipColumn,
        String lastLoginColumn,
        String loggedColumn,
        AuthHashAlgorithm passwordHash,
        int pbkdf2Rounds
    ) {}

    public record LimboConfig(
        String name,
        String targetServer,
        int readTimeoutSeconds,
        long worldTime,
        String floorBlock,
        SpawnConfig spawn
    ) {}

    public record SpawnConfig(double x, double y, double z, float yaw, float pitch) {}

    public record DiscordConfig(
        boolean enabled,
        String botToken,
        String channelId,
        List<String> allowedUserIds,
        List<String> allowedRoleIds,
        int approvalTimeoutSeconds
    ) {}

    public record SecurityConfig(List<String> protectedPlayers, int minPasswordLength, boolean disconnectOnLogout) {}
}
