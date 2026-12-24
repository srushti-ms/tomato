package com.tomato.auth.security;




import com.tomato.auth.service.*;
import com.tomato.auth.security.*;
import com.tomato.auth.dto.*;
import com.tomato.auth.controller.*;
import java.util.Locale;
public final class EmailNormalizer {
    private EmailNormalizer() {}
    public static String normalize(String email) { return email == null ? null : email.trim().toLowerCase(Locale.ROOT); }
}
