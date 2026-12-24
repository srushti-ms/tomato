package com.tomato.auth.security;




import com.tomato.auth.service.*;
import com.tomato.auth.security.*;
import com.tomato.auth.dto.*;
import com.tomato.auth.controller.*;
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
