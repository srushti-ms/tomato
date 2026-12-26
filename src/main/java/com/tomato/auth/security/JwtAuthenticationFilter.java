package com.tomato.auth.security;




import com.tomato.auth.service.*;
import com.tomato.auth.security.*;
import com.tomato.auth.dto.*;
import com.tomato.auth.controller.*;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.util.List;
import org.springframework.security.authentication.*;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.web.filter.OncePerRequestFilter;
public class JwtAuthenticationFilter extends OncePerRequestFilter {
    private final JwtService jwt;
    private final SecurityErrorHandler errors;
    public JwtAuthenticationFilter(JwtService jwt, SecurityErrorHandler errors) { this.jwt=jwt; this.errors=errors; }
    // SSE responses are finished by a servlet ASYNC dispatch that re-enters the security
    // chain. OncePerRequestFilter skips async dispatches by default, which left that
    // dispatch unauthenticated and denied. Re-authenticate it with the same bearer token
    // so the already authorized stream can complete its response.
    @Override protected boolean shouldNotFilterAsyncDispatch() { return false; }
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
        throws ServletException, IOException {
        String header=req.getHeader("Authorization");
        if (header == null) { chain.doFilter(req,res); return; }
        try {
            if (!header.regionMatches(true,0,"Bearer ",0,7) || header.length() <= 7) throw new IllegalArgumentException();
            var p=jwt.validate(header.substring(7));
            var context=SecurityContextHolder.createEmptyContext();
            context.setAuthentication(new UsernamePasswordAuthenticationToken(p,null,
                List.of(new SimpleGrantedAuthority("ROLE_"+p.role().name()))));
            SecurityContextHolder.setContext(context);
        } catch (JwtException | IllegalArgumentException ex) {
            SecurityContextHolder.clearContext();
            errors.commence(req,res,new BadCredentialsException("Invalid bearer token")); return;
        }
        chain.doFilter(req,res);
    }
}
