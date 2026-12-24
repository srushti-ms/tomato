package com.tomato.auth.security;
import com.tomato.auth.controller.AuthController;
import com.tomato.auth.service.AuthService;

import com.tomato.user.dto.UserResponse;
import com.tomato.config.JwtConfig;
import com.tomato.auth.security.SecurityConfig;
import com.tomato.user.entity.Role;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest({AuthController.class, SecurityWebTests.RoleEndpoint.class})
@Import({SecurityConfig.class, JwtConfig.class, JwtService.class, SecurityErrorHandler.class, SecurityWebTests.RoleEndpoint.class})
class SecurityWebTests {
    private static final String SECRET = UUID.randomUUID().toString() + UUID.randomUUID();
    private static final UUID ID = UUID.randomUUID();
    @DynamicPropertySource static void properties(DynamicPropertyRegistry r) {
        r.add("tomato.jwt.secret", () -> SECRET);
    }
    @Autowired MockMvc mvc;
    @Autowired JwtEncoder encoder;
    @MockBean AuthService auth;

    private String token(Instant issued, Instant expires) {
        var claims = JwtClaimsSet.builder().issuer("tomato").subject(ID.toString())
            .issuedAt(issued).expiresAt(expires).claim("userId", ID.toString())
            .claim("email", "test@example.com").claim("role", "CUSTOMER").build();
        return encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims)).getTokenValue();
    }
    @Test void validJwtSuppliesIdentityFromSecurityContext() throws Exception {
        when(auth.currentUser(ID)).thenReturn(new UserResponse(ID, "test@example.com", Role.CUSTOMER, null, null, null));
        Instant now = Instant.now();
        mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + token(now, now.plusSeconds(300)))
                .param("userId", UUID.randomUUID().toString()))
            .andExpect(status().isOk()).andExpect(jsonPath("$.data.id").value(ID.toString()))
            .andExpect(jsonPath("$.data.role").value("CUSTOMER"));
        verify(auth).currentUser(ID);
    }
    @Test void missingMalformedAndExpiredTokensAreUnauthorized() throws Exception {
        mvc.perform(get("/api/auth/me")).andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.message").value("Unauthorized"));
        mvc.perform(get("/api/auth/me").header("Authorization", "Bearer invalid")).andExpect(status().isUnauthorized());
        Instant now = Instant.now();
        mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + token(now.minusSeconds(600), now.minusSeconds(300))))
            .andExpect(status().isUnauthorized());
        verifyNoInteractions(auth);
    }
    @org.springframework.web.bind.annotation.RestController
    static class RoleEndpoint {
        @org.springframework.web.bind.annotation.GetMapping("/test/admin")
        @org.springframework.security.access.prepost.PreAuthorize("hasRole('ADMIN')")
        String admin() { return "admin"; }
    }
    @Test void insufficientRoleIsForbidden() throws Exception {
        Instant now = Instant.now();
        mvc.perform(get("/test/admin").header("Authorization", "Bearer " + token(now, now.plusSeconds(300))))
            .andExpect(status().isForbidden()).andExpect(jsonPath("$.message").value("Forbidden"));
    }
    @Test void protectedByDefault() throws Exception {
        mvc.perform(get("/api/private")).andExpect(status().isUnauthorized());
    }
}
