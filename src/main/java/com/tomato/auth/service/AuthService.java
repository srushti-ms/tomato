package com.tomato.auth.service;

import com.tomato.auth.service.*;
import com.tomato.auth.dto.*;
import com.tomato.auth.security.*;
import com.tomato.common.exception.ApiException;
import com.tomato.user.entity.*;
import com.tomato.user.repository.*;
import com.tomato.user.dto.*;
import com.tomato.restaurant.entity.*;
import com.tomato.restaurant.repository.RestaurantProfileRepository;
import com.tomato.rider.entity.*;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
@Service
public class AuthService {
    private final UserRepository users;
    private final PasswordEncoder passwords;
    private final JwtService jwt;
    private final RestaurantProfileRepository restaurants;
    private final String dummyHash;
    public AuthService(UserRepository users, PasswordEncoder passwords, JwtService jwt, RestaurantProfileRepository restaurants) {
        this.users=users; this.passwords=passwords; this.jwt=jwt;
        this.restaurants=restaurants;
        this.dummyHash=passwords.encode(UUID.randomUUID().toString());
    }
    @Transactional
    public UserResponse register(RegisterRequest request) {
        Role role;
        try { role=Role.valueOf(request.role()); }
        catch (IllegalArgumentException | NullPointerException ex) { throw ApiException.badRequest("Invalid role"); }
        if (role == Role.ADMIN) throw ApiException.forbidden("Public admin registration is disabled");
        String email=EmailNormalizer.normalize(request.email());
        if (users.findByEmail(email).isPresent()) throw ApiException.conflict("Email already registered");
        var user=new User(email,role,request.address(),request.latitude(),request.longitude());
        user.initializeLogin(passwords.encode(request.password()));
        if (role == Role.RESTAURANT) {
            String name=request.restaurantName();
            if (name == null || name.isBlank()) name=email.substring(0,email.indexOf('@'));
            user.initializeRestaurant(name.substring(0,Math.min(200,name.length())),request.description());
        }
        if (role == Role.RIDER) user.initializeRider();
        User saved;
        try { saved = users.saveAndFlush(user); }
        catch (DataIntegrityViolationException ex) { throw ApiException.conflict("Email already registered"); }
        return response(saved);
    }
    @Transactional(readOnly=true)
    public LoginResponse login(LoginRequest request) {
        var user=users.findByEmail(EmailNormalizer.normalize(request.email())).orElse(null);
        boolean matches=PasswordPolicy.fitsBcrypt(request.password())
            && passwords.matches(request.password(), user == null ? dummyHash : user.getLogin().getPasswordHash());
        if (user == null || !matches) throw ApiException.unauthorized("Invalid email or password");
        return new LoginResponse(jwt.generate(user),response(user));
    }
    @Transactional(readOnly=true)
    public UserResponse currentUser(UUID id) {
        return users.findById(id).map(this::response)
            .orElseThrow(() -> ApiException.unauthorized("Unauthorized"));
    }
    private UserResponse response(User user) {
        UUID restaurantId = user.getRole() == Role.RESTAURANT
                ? restaurants.findByUser_Id(user.getId()).map(RestaurantProfile::getId).orElse(null) : null;
        return UserResponse.from(user, restaurantId);
    }
}
