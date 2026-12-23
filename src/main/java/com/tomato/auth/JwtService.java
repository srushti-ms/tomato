package com.tomato.auth;
import com.tomato.config.JwtProperties;
import com.tomato.user.*;
import java.time.Instant;
import java.util.UUID;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.stereotype.Service;
@Service
public class JwtService {
    private final JwtEncoder encoder;
    private final JwtDecoder decoder;
    private final JwtProperties properties;
    public JwtService(JwtEncoder encoder, JwtDecoder decoder, JwtProperties properties) {
        this.encoder=encoder; this.decoder=decoder; this.properties=properties;
    }
    public String generate(User user) {
        Instant now = Instant.now();
        var claims = JwtClaimsSet.builder().issuer("tomato").subject(user.getId().toString())
            .issuedAt(now).expiresAt(now.plus(properties.expiration()))
            .claim("userId", user.getId().toString()).claim("email", user.getEmail())
            .claim("role", user.getRole().name()).build();
        return encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims)).getTokenValue();
    }
    public TomatoPrincipal validate(String token) {
        Jwt jwt = decoder.decode(token);
        try {
            String id=jwt.getClaimAsString("userId"), email=jwt.getClaimAsString("email"), role=jwt.getClaimAsString("role");
            if (id == null || !id.equals(jwt.getSubject()) || email == null || email.isBlank() || role == null
                || jwt.getIssuedAt() == null || jwt.getExpiresAt() == null || !jwt.getExpiresAt().isAfter(Instant.now()))
                throw new IllegalArgumentException();
            return new TomatoPrincipal(UUID.fromString(id), email, Role.valueOf(role));
        } catch (IllegalArgumentException | ClassCastException ex) { throw new BadJwtException("Invalid token claims"); }
    }
}
