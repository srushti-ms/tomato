package com.tomato.auth;
import com.tomato.user.Role;
import java.security.Principal;
import java.util.UUID;
public record TomatoPrincipal(UUID userId, String email, Role role) implements Principal {
    public String getName() { return userId.toString(); }
}
