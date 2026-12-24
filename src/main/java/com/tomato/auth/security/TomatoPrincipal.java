package com.tomato.auth.security;




import com.tomato.auth.service.*;
import com.tomato.auth.security.*;
import com.tomato.auth.dto.*;
import com.tomato.auth.controller.*;
import com.tomato.user.entity.Role;
import java.security.Principal;
import java.util.UUID;
public record TomatoPrincipal(UUID userId, String email, Role role) implements Principal {
    public String getName() { return userId.toString(); }
}
