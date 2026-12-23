package com.tomato.auth;

import com.tomato.auth.dto.RegisterRequest;
import com.tomato.common.exception.ApiException;
import com.tomato.user.*;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class AuthServiceTests {
    private final UserRepository users = mock(UserRepository.class);
    private final BCryptPasswordEncoder passwords = new BCryptPasswordEncoder(4);
    private final AuthService auth = new AuthService(users, passwords, mock(JwtService.class));
    private RegisterRequest request(String role) {
        return new RegisterRequest(" User@Example.com ", "SecurePass123!", role, null, null, null, null, null);
    }
    @Test void rejectsAdminBeforeSaving() {
        assertThatThrownBy(() -> auth.register(request("ADMIN"))).isInstanceOfSatisfying(ApiException.class,
            e -> assertThat(e.status()).isEqualTo(HttpStatus.FORBIDDEN));
        verifyNoInteractions(users);
    }
    @Test void createsProfilesAndHashesPasswords() {
        when(users.saveAndFlush(any())).thenAnswer(i -> i.getArgument(0));
        for (String role : new String[]{"CUSTOMER", "RESTAURANT", "RIDER"}) auth.register(request(role));
        var captor = ArgumentCaptor.forClass(User.class);
        verify(users, times(3)).saveAndFlush(captor.capture());
        var saved = captor.getAllValues();
        assertThat(saved.get(0).getEmail()).isEqualTo("user@example.com");
        assertThat(passwords.matches("SecurePass123!", saved.get(0).getLogin().getPasswordHash())).isTrue();
        assertThat(saved.get(0).getLogin().getPasswordHash()).isNotEqualTo("SecurePass123!");
        assertThat(saved.get(1).getRestaurantProfile()).isNotNull();
        assertThat(saved.get(2).getRiderProfile().getCapacity()).isEqualTo(2);
        assertThat(saved.get(2).getRiderProfile().isAvailable()).isTrue();
    }
    @Test void rejectsDuplicateEmail() {
        when(users.findByEmail("user@example.com")).thenReturn(Optional.of(new User("user@example.com", Role.CUSTOMER, null, null, null)));
        assertThatThrownBy(() -> auth.register(request("CUSTOMER"))).isInstanceOfSatisfying(ApiException.class,
            e -> assertThat(e.status()).isEqualTo(HttpStatus.CONFLICT));
        verify(users, never()).saveAndFlush(any());
    }
}
