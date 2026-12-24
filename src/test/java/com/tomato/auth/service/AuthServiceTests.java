package com.tomato.auth.service;
import com.tomato.auth.security.JwtService;
import com.tomato.auth.controller.*;
import com.tomato.auth.security.*;
import com.tomato.auth.dto.*;
import com.tomato.auth.service.*;
import com.tomato.user.dto.*;
import com.tomato.user.entity.*;
import com.tomato.user.repository.*;
import com.tomato.restaurant.dto.*;
import com.tomato.restaurant.entity.*;
import com.tomato.restaurant.repository.*;
import com.tomato.restaurant.service.*;
import com.tomato.menu.dto.*;
import com.tomato.menu.entity.*;
import com.tomato.menu.repository.*;
import com.tomato.menu.service.*;
import com.tomato.order.controller.*;
import com.tomato.order.dto.*;
import com.tomato.order.entity.*;
import com.tomato.order.repository.*;
import com.tomato.order.service.*;
import com.tomato.payment.dto.*;
import com.tomato.payment.entity.*;
import com.tomato.payment.repository.*;
import com.tomato.payment.service.*;
import com.tomato.rider.controller.*;
import com.tomato.rider.dto.*;
import com.tomato.rider.entity.*;
import com.tomato.rider.repository.*;
import com.tomato.rider.service.*;
import com.tomato.tracking.dto.*;
import com.tomato.tracking.service.*;
import com.tomato.dispatch.controller.*;
import com.tomato.dispatch.dto.*;
import com.tomato.dispatch.entity.*;
import com.tomato.dispatch.repository.*;
import com.tomato.dispatch.service.*;
import com.tomato.auth.dto.RegisterRequest;
import com.tomato.common.exception.ApiException;
import com.tomato.user.entity.*;
import com.tomato.user.repository.*;
import com.tomato.user.dto.*;
import com.tomato.restaurant.entity.*;
import com.tomato.rider.entity.*;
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

