package dev.aydogan.fakelobbyauth.auth;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.aydogan.fakelobbyauth.config.AuthHashAlgorithm;
import dev.aydogan.fakelobbyauth.config.PluginConfig;
import dev.aydogan.fakelobbyauth.db.AuthAccount;
import dev.aydogan.fakelobbyauth.db.PasswordHash;
import org.junit.jupiter.api.Test;

class PasswordHasherTest {
    @Test
    void verifiesAuthMePbkdf2Fixture() {
        PasswordHasher hasher = new PasswordHasher(authme(AuthHashAlgorithm.PBKDF2, "", 4128));
        AuthAccount account = account("pbkdf2_sha256$4128$3469b0d48b702046$DC8A54351008C6054E12FB19E0BF8A4EA6D4165E0EDC97A1ECD15231037C382DE5BF85D07D5BC9D1ADF9BBFE4CE257C6059FB1B9FF65DB69D8B205F064BE0DA9", null);

        assertTrue(hasher.verify("PassWord1", account));
        assertFalse(hasher.verify("wrong", account));
    }

    @Test
    void verifiesAuthMePbkdf2Base64Fixture() {
        PasswordHasher hasher = new PasswordHasher(authme(AuthHashAlgorithm.PBKDF2BASE64, "", 4128));
        AuthAccount account = account("pbkdf2$120000$JddgMm9rNhbYNfEmf4pOKA==$RcAMtgm/KnKFxfNOpg95tb7s5OzB2Fv4Wj1HOAI/TWY=", null);

        assertTrue(hasher.verify("azerty123", account));
        assertFalse(hasher.verify("wrong", account));
    }

    @Test
    void hashesAndVerifiesSha256() {
        PasswordHasher hasher = new PasswordHasher(authme(AuthHashAlgorithm.SHA256, "", 10_000));
        PasswordHash hash = hasher.hash("secret123", "Player");

        assertTrue(hasher.verify("secret123", account(hash.hash(), null)));
        assertFalse(hasher.verify("secret124", account(hash.hash(), null)));
    }

    @Test
    void hashesAndVerifiesSeparateSaltAlgorithms() {
        PasswordHasher sha256 = new PasswordHasher(authme(AuthHashAlgorithm.SALTEDSHA256, "salt", 10_000));
        PasswordHash sha256Hash = sha256.hash("secret123", "Player");
        assertTrue(sha256.verify("secret123", account(sha256Hash.hash(), sha256Hash.salt())));

        PasswordHasher sha512 = new PasswordHasher(authme(AuthHashAlgorithm.SALTEDSHA512, "salt", 10_000));
        PasswordHash sha512Hash = sha512.hash("secret123", "Player");
        assertTrue(sha512.verify("secret123", account(sha512Hash.hash(), sha512Hash.salt())));
    }

    @Test
    void hashesAndVerifiesBcryptVariants() {
        PasswordHasher bcrypt = new PasswordHasher(authme(AuthHashAlgorithm.BCRYPT, "", 10_000));
        PasswordHash bcryptHash = bcrypt.hash("secret123", "Player");
        assertTrue(bcrypt.verify("secret123", account(bcryptHash.hash(), null)));

        PasswordHasher bcrypt2y = new PasswordHasher(authme(AuthHashAlgorithm.BCRYPT2Y, "", 10_000));
        PasswordHash bcrypt2yHash = bcrypt2y.hash("secret123", "Player");
        assertTrue(bcrypt2y.verify("secret123", account(bcrypt2yHash.hash(), null)));
    }

    private static AuthAccount account(String hash, String salt) {
        return new AuthAccount("player", "Player", hash, salt, "127.0.0.1");
    }

    private static PluginConfig.AuthMeConfig authme(AuthHashAlgorithm algorithm, String saltColumn, int rounds) {
        return new PluginConfig.AuthMeConfig(
            "authme",
            "id",
            "username",
            "realname",
            "password",
            saltColumn,
            "ip",
            "lastlogin",
            "isLogged",
            algorithm,
            rounds
        );
    }
}
