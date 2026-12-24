package com.tomato.order.controller;
import com.tomato.order.service.OrderService;

import com.tomato.auth.security.*;
import com.tomato.auth.service.*;
import com.tomato.config.JwtConfig;
import com.tomato.auth.security.SecurityConfig;
import com.tomato.menu.controller.MenuController;
import com.tomato.menu.service.MenuService;
import com.tomato.user.entity.Role;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest({MenuController.class, OrderController.class})
@Import({SecurityConfig.class, JwtConfig.class, JwtService.class, SecurityErrorHandler.class})
class OrderApiSecurityTests {
    private static final String SECRET=UUID.randomUUID().toString()+UUID.randomUUID();
    @DynamicPropertySource static void properties(DynamicPropertyRegistry r) { r.add("tomato.jwt.secret", () -> SECRET); }
    @Autowired MockMvc mvc;
    @Autowired JwtEncoder encoder;
    @MockitoBean MenuService menus;
    @MockitoBean OrderService orders;

    String token(Role role) {
        var now=Instant.now(); String id=UUID.randomUUID().toString();
        var claims=JwtClaimsSet.builder().issuer("tomato").subject(id).issuedAt(now).expiresAt(now.plusSeconds(300))
            .claim("userId",id).claim("email","test@example.com").claim("role",role.name()).build();
        return encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(),claims)).getTokenValue();
    }
    @Test void customersCannotManageMenusOrActivateRestaurants() throws Exception {
        String auth="Bearer "+token(Role.CUSTOMER);
        mvc.perform(get("/api/restaurant/menu-items").header("Authorization",auth)).andExpect(status().isForbidden());
        mvc.perform(patch("/api/restaurants/"+UUID.randomUUID()+"/active?active=true").header("Authorization",auth))
            .andExpect(status().isForbidden());
        verifyNoInteractions(menus);
    }
    @Test void restaurantsCannotPlaceOrders() throws Exception {
        mvc.perform(post("/api/orders").header("Authorization","Bearer "+token(Role.RESTAURANT))
            .contentType("application/json").content("{\"restaurantId\":\""+UUID.randomUUID()+"\",\"items\":[{\"menuItemId\":\""+UUID.randomUUID()+"\",\"quantity\":1}]}"))
            .andExpect(status().isForbidden());
        verifyNoInteractions(orders);
    }
    @Test void missingAuthenticationIsRejected() throws Exception {
        mvc.perform(get("/api/orders")).andExpect(status().isUnauthorized());
        verifyNoInteractions(orders);
    }
}
