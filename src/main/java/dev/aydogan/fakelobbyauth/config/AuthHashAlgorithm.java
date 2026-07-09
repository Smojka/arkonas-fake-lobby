package dev.aydogan.fakelobbyauth.config;

import java.util.Locale;
import java.util.Set;

public enum AuthHashAlgorithm {
    ARGON2,
    ARGON2ID,
    BCRYPT,
    BCRYPT2Y,
    PBKDF2,
    PBKDF2BASE64,
    SHA256,
    SALTEDSHA256,
    SALTEDSHA512;

    private static final Set<AuthHashAlgorithm> SUPPORTED = Set.of(values());

    public static AuthHashAlgorithm parse(String value) {
        try {
            AuthHashAlgorithm algorithm = valueOf(value.trim().toUpperCase(Locale.ROOT));
            if (SUPPORTED.contains(algorithm)) {
                return algorithm;
            }
        } catch (RuntimeException ignored) {
            // Convert all invalid config values to the same fail-fast error below.
        }
        throw new IllegalArgumentException("Unsupported AuthMe passwordHash: " + value);
    }
}
