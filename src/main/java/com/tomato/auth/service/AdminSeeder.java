package com.tomato.auth.service;

import com.tomato.auth.security.*;


import com.tomato.auth.service.*;
import com.tomato.auth.dto.*;
import com.tomato.user.entity.*;
import com.tomato.user.repository.*;
import com.tomato.user.dto.*;
import com.tomato.restaurant.entity.*;
import com.tomato.rider.entity.*;
import jakarta.validation.Validator;
import jakarta.validation.constraints.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.jdbc.core.JdbcTemplate;
@Component
public class AdminSeeder implements ApplicationRunner {
    private final UserRepository users;
    private final PasswordEncoder passwords;
    private final Validator validator;
    private final JdbcTemplate jdbc;
    private final String email;
    private final String password;
    public AdminSeeder(UserRepository users, PasswordEncoder passwords, Validator validator, JdbcTemplate jdbc,
            @Value("${tomato.admin.email:}") String email, @Value("${tomato.admin.password:}") String password) {
        this.users=users; this.passwords=passwords; this.validator=validator; this.jdbc=jdbc;
        this.email=EmailNormalizer.normalize(email); this.password=password;
    }
    record SeedEmail(@NotBlank @Email @Size(max=254) String value) {}
    @Override @Transactional
    public void run(ApplicationArguments args) {
        if ((email == null || email.isBlank()) && (password == null || password.isBlank())) return;
        if (!validator.validate(new SeedEmail(email)).isEmpty() || !PasswordPolicy.isStrong(password))
            throw new IllegalStateException("Admin seed configuration is invalid");
        // Serialize seed attempts across application instances within this transaction.
        jdbc.execute("SELECT pg_advisory_xact_lock(714602913)");
        var existing=users.findByEmail(email);
        if (existing.isPresent()) {
            if (existing.get().getRole() != Role.ADMIN) throw new IllegalStateException("Admin seed email belongs to a non-admin account");
            return;
        }
        var admin=new User(email,Role.ADMIN,null,null,null);
        admin.initializeLogin(passwords.encode(password));
        users.saveAndFlush(admin);
    }
}
