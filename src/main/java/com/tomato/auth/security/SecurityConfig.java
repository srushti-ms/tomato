package com.tomato.auth.security;


import com.tomato.auth.dto.*;
import com.tomato.auth.controller.*;
import com.tomato.auth.security.*;
import com.tomato.auth.service.*;
import org.springframework.context.annotation.*;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
@Configuration
@EnableMethodSecurity
public class SecurityConfig {
    @Bean PasswordEncoder passwordEncoder() { return new BCryptPasswordEncoder(); }
    @Bean SecurityFilterChain securityFilterChain(HttpSecurity http, JwtService jwt, SecurityErrorHandler errors) throws Exception {
        return http.csrf(csrf -> csrf.disable())
            .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .exceptionHandling(e -> e.authenticationEntryPoint(errors).accessDeniedHandler(errors))
            .authorizeHttpRequests(r -> r
                // Single anonymous endpoint for evaluation tooling; the handler still
                // enforces the app.evaluator.enabled flag for every request.
                .requestMatchers(HttpMethod.POST,"/api/eval/actors").permitAll()
                .requestMatchers(HttpMethod.POST,"/api/auth/register","/api/auth/login","/api/payments/webhook").permitAll()
                .requestMatchers("/docs","/docs/**","/swagger-ui/**","/v3/api-docs","/v3/api-docs/**","/actuator/health").permitAll()
                .anyRequest().authenticated())
            .addFilterBefore(new JwtAuthenticationFilter(jwt,errors), UsernamePasswordAuthenticationFilter.class).build();
    }
}
