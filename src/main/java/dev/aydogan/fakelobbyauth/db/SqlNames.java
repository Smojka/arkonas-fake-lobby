package dev.aydogan.fakelobbyauth.db;

import java.util.Arrays;
import java.util.regex.Pattern;

final class SqlNames {
    private static final Pattern IDENTIFIER = Pattern.compile("[A-Za-z0-9_]+");

    private SqlNames() {}

    static String quote(String identifier) {
        String[] parts = identifier.split("\\.");
        return Arrays.stream(parts)
            .map(SqlNames::quoteSingle)
            .reduce((left, right) -> left + "." + right)
            .orElseThrow();
    }

    private static String quoteSingle(String identifier) {
        if (!IDENTIFIER.matcher(identifier).matches()) {
            throw new IllegalArgumentException("Unsafe SQL identifier in config: " + identifier);
        }
        return "`" + identifier + "`";
    }
}
