package dev.aydogan.fakelobbyauth.db;

public record PasswordHash(String hash, String salt) {
    public PasswordHash(String hash) {
        this(hash, null);
    }
}
