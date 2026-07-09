package dev.aydogan.fakelobbyauth.db;

public record AuthAccount(
    String username,
    String realName,
    String passwordHash,
    String salt,
    String lastIp
) {}
