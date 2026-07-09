package dev.aydogan.fakelobbyauth.db;

import java.util.UUID;

public record PendingApproval(
    String token,
    UUID playerUuid,
    String username,
    String realName,
    String ip,
    long requestedAt,
    long expiresAt
) {}
