package com.tomato.auth;
import java.nio.charset.StandardCharsets;
public final class PasswordPolicy {
    private PasswordPolicy() {}
    public static boolean fitsBcrypt(String p) {
        return p != null && p.getBytes(StandardCharsets.UTF_8).length <= 72;
    }
    public static boolean isStrong(String p) {
        return fitsBcrypt(p) && p.length() >= 12 && p.codePoints().anyMatch(Character::isUpperCase)
            && p.codePoints().anyMatch(Character::isLowerCase) && p.codePoints().anyMatch(Character::isDigit)
            && p.codePoints().anyMatch(c -> !Character.isLetterOrDigit(c) && !Character.isWhitespace(c));
    }
}
