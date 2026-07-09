package dev.aydogan.fakelobbyauth.auth;

import dev.aydogan.fakelobbyauth.config.AuthHashAlgorithm;
import dev.aydogan.fakelobbyauth.config.PluginConfig;
import dev.aydogan.fakelobbyauth.db.AuthAccount;
import dev.aydogan.fakelobbyauth.db.PasswordHash;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.security.spec.InvalidKeySpecException;
import java.security.spec.KeySpec;
import java.util.Base64;
import java.util.HexFormat;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import org.bouncycastle.crypto.generators.Argon2BytesGenerator;
import org.bouncycastle.crypto.generators.OpenBSDBCrypt;
import org.bouncycastle.crypto.params.Argon2Parameters;

public final class PasswordHasher {
    private static final int BCRYPT_COST = 10;
    private static final int ARGON2_ITERATIONS = 2;
    private static final int ARGON2_MEMORY_KB = 65_536;
    private static final int ARGON2_PARALLELISM = 1;
    private static final int ARGON2_SALT_BYTES = 16;
    private static final int ARGON2_HASH_BYTES = 32;
    private static final int PBKDF2_KEY_BYTES = 64;
    private static final int PBKDF2BASE64_SALT_BYTES = 16;
    private static final int PBKDF2BASE64_HASH_BYTES = 32;

    private final AuthHashAlgorithm algorithm;
    private final int pbkdf2Rounds;
    private final SecureRandom secureRandom = new SecureRandom();

    public PasswordHasher(PluginConfig.AuthMeConfig config) {
        this.algorithm = config.passwordHash();
        this.pbkdf2Rounds = config.pbkdf2Rounds();
    }

    public PasswordHash hash(String password, String username) {
        return switch (algorithm) {
            case BCRYPT -> new PasswordHash(bcrypt("2a", password));
            case BCRYPT2Y -> new PasswordHash(bcrypt("2y", password));
            case ARGON2 -> new PasswordHash(argon2(password, Argon2Parameters.ARGON2_i, "argon2i"));
            case ARGON2ID -> new PasswordHash(argon2(password, Argon2Parameters.ARGON2_id, "argon2id"));
            case PBKDF2 -> new PasswordHash(pbkdf2(password, randomHex(16), pbkdf2Rounds));
            case PBKDF2BASE64 -> {
                String salt = randomBase64(PBKDF2BASE64_SALT_BYTES);
                yield new PasswordHash(pbkdf2Base64(password, salt, pbkdf2Rounds));
            }
            case SHA256 -> {
                String salt = randomHex(16);
                yield new PasswordHash("$SHA$" + salt + "$" + sha256Hex(sha256Hex(password) + salt));
            }
            case SALTEDSHA256 -> {
                String salt = randomHex(32);
                yield new PasswordHash(sha256Hex(password + salt), salt);
            }
            case SALTEDSHA512 -> {
                String salt = randomHex(32);
                yield new PasswordHash(sha512Hex(password + salt), salt);
            }
        };
    }

    public boolean verify(String password, AuthAccount account) {
        return switch (algorithm) {
            case BCRYPT, BCRYPT2Y -> verifyBcrypt(password, account.passwordHash());
            case ARGON2 -> verifyArgon2(password, account.passwordHash(), Argon2Parameters.ARGON2_i, "argon2i");
            case ARGON2ID -> verifyArgon2(password, account.passwordHash(), Argon2Parameters.ARGON2_id, "argon2id");
            case PBKDF2 -> verifyPbkdf2(password, account.passwordHash());
            case PBKDF2BASE64 -> verifyPbkdf2Base64(password, account.passwordHash());
            case SHA256 -> verifySha256(password, account.passwordHash());
            case SALTEDSHA256 -> constantEquals(account.passwordHash(), sha256Hex(password + nullToEmpty(account.salt())));
            case SALTEDSHA512 -> constantEquals(account.passwordHash(), sha512Hex(password + nullToEmpty(account.salt())));
        };
    }

    private String bcrypt(String version, String password) {
        byte[] salt = new byte[16];
        secureRandom.nextBytes(salt);
        return OpenBSDBCrypt.generate(version, password.toCharArray(), salt, BCRYPT_COST);
    }

    private static boolean verifyBcrypt(String password, String hash) {
        try {
            return OpenBSDBCrypt.checkPassword(hash, password.toCharArray());
        } catch (RuntimeException ignored) {
            return false;
        }
    }

    private String argon2(String password, int type, String label) {
        byte[] salt = new byte[ARGON2_SALT_BYTES];
        secureRandom.nextBytes(salt);
        byte[] hash = deriveArgon2(password.toCharArray(), salt, type, ARGON2_ITERATIONS, ARGON2_MEMORY_KB, ARGON2_PARALLELISM, ARGON2_HASH_BYTES);
        Base64.Encoder encoder = Base64.getEncoder().withoutPadding();
        return "$" + label + "$v=19$m=" + ARGON2_MEMORY_KB + ",t=" + ARGON2_ITERATIONS + ",p=" + ARGON2_PARALLELISM
            + "$" + encoder.encodeToString(salt)
            + "$" + encoder.encodeToString(hash);
    }

    private static boolean verifyArgon2(String password, String stored, int type, String expectedLabel) {
        String[] parts = stored.split("\\$");
        if (parts.length != 6 || !expectedLabel.equals(parts[1])) {
            return false;
        }
        try {
            int[] params = parseArgon2Params(parts[3]);
            byte[] salt = decodeNoPadding(parts[4]);
            byte[] expected = decodeNoPadding(parts[5]);
            byte[] computed = deriveArgon2(password.toCharArray(), salt, type, params[1], params[0], params[2], expected.length);
            return MessageDigest.isEqual(computed, expected);
        } catch (RuntimeException ignored) {
            return false;
        }
    }

    private static byte[] deriveArgon2(char[] password, byte[] salt, int type, int iterations, int memoryKb, int parallelism, int hashLength) {
        Argon2Parameters params = new Argon2Parameters.Builder(type)
            .withVersion(Argon2Parameters.ARGON2_VERSION_13)
            .withIterations(iterations)
            .withMemoryAsKB(memoryKb)
            .withParallelism(parallelism)
            .withSalt(salt)
            .build();
        Argon2BytesGenerator generator = new Argon2BytesGenerator();
        generator.init(params);
        byte[] output = new byte[hashLength];
        generator.generateBytes(password, output);
        return output;
    }

    private static int[] parseArgon2Params(String value) {
        int[] result = new int[3];
        for (String item : value.split(",")) {
            String[] pair = item.split("=");
            int parsed = Integer.parseInt(pair[1]);
            switch (pair[0]) {
                case "m" -> result[0] = parsed;
                case "t" -> result[1] = parsed;
                case "p" -> result[2] = parsed;
                default -> throw new IllegalArgumentException("Unknown Argon2 param " + pair[0]);
            }
        }
        return result;
    }

    private String pbkdf2(String password, String salt, int rounds) {
        byte[] derived = derivePbkdf2(password, salt.getBytes(StandardCharsets.UTF_8), rounds, PBKDF2_KEY_BYTES);
        return "pbkdf2_sha256$" + rounds + "$" + salt + "$" + HexFormat.of().formatHex(derived).toUpperCase(java.util.Locale.ROOT);
    }

    private static boolean verifyPbkdf2(String password, String stored) {
        String[] parts = stored.split("\\$");
        if (parts.length != 4) {
            return false;
        }
        try {
            int rounds = Integer.parseInt(parts[1]);
            byte[] expected = HexFormat.of().parseHex(parts[3]);
            byte[] actual = derivePbkdf2(password, parts[2].getBytes(StandardCharsets.UTF_8), rounds, expected.length);
            return MessageDigest.isEqual(actual, expected);
        } catch (RuntimeException ignored) {
            return false;
        }
    }

    private String pbkdf2Base64(String password, String salt, int rounds) {
        byte[] saltBytes = Base64.getDecoder().decode(salt);
        byte[] derived = derivePbkdf2(password, saltBytes, rounds, PBKDF2BASE64_HASH_BYTES);
        return "pbkdf2$" + rounds + "$" + salt + "$" + Base64.getEncoder().encodeToString(derived);
    }

    private static boolean verifyPbkdf2Base64(String password, String stored) {
        String[] parts = stored.split("\\$");
        if (parts.length != 4) {
            return false;
        }
        try {
            int rounds = Integer.parseInt(parts[1]);
            byte[] salt = Base64.getDecoder().decode(parts[2]);
            byte[] expected = Base64.getDecoder().decode(parts[3]);
            byte[] actual = derivePbkdf2(password, salt, rounds, expected.length);
            return MessageDigest.isEqual(actual, expected);
        } catch (RuntimeException ignored) {
            return false;
        }
    }

    private static byte[] derivePbkdf2(String password, byte[] salt, int rounds, int keyBytes) {
        try {
            KeySpec spec = new PBEKeySpec(password.toCharArray(), salt, rounds, keyBytes * 8);
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
        } catch (NoSuchAlgorithmException | InvalidKeySpecException e) {
            throw new IllegalStateException("PBKDF2WithHmacSHA256 is unavailable", e);
        }
    }

    private static boolean verifySha256(String password, String stored) {
        String[] parts = stored.split("\\$");
        if (parts.length != 4) {
            return false;
        }
        return constantEquals(stored, "$SHA$" + parts[2] + "$" + sha256Hex(sha256Hex(password) + parts[2]));
    }

    private String randomHex(int chars) {
        byte[] bytes = new byte[(chars + 1) / 2];
        secureRandom.nextBytes(bytes);
        return HexFormat.of().formatHex(bytes).substring(0, chars);
    }

    private String randomBase64(int bytes) {
        byte[] salt = new byte[bytes];
        secureRandom.nextBytes(salt);
        return Base64.getEncoder().encodeToString(salt);
    }

    private static String sha256Hex(String value) {
        return digestHex("SHA-256", value);
    }

    private static String sha512Hex(String value) {
        return digestHex("SHA-512", value);
    }

    private static String digestHex(String algorithm, String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance(algorithm);
            return HexFormat.of().formatHex(digest.digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(algorithm + " is unavailable", e);
        }
    }

    private static byte[] decodeNoPadding(String value) {
        return switch (value.length() % 4) {
            case 2 -> Base64.getDecoder().decode(value + "==");
            case 3 -> Base64.getDecoder().decode(value + "=");
            default -> Base64.getDecoder().decode(value);
        };
    }

    private static boolean constantEquals(String left, String right) {
        return MessageDigest.isEqual(
            nullToEmpty(left).getBytes(StandardCharsets.UTF_8),
            nullToEmpty(right).getBytes(StandardCharsets.UTF_8)
        );
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }
}
