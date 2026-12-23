package com.tomato.config;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import java.nio.charset.StandardCharsets;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.*;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;
@Configuration
@EnableConfigurationProperties(JwtProperties.class)
public class JwtConfig {
    @Bean SecretKey jwtKey(JwtProperties p) {
        byte[] bytes = p.secret() == null ? new byte[0] : p.secret().getBytes(StandardCharsets.UTF_8);
        if (bytes.length < 32 || p.expiration() == null || p.expiration().isNegative() || p.expiration().isZero())
            throw new IllegalStateException("Configure a JWT secret of at least 32 UTF-8 bytes and a positive expiration");
        return new SecretKeySpec(bytes, "HmacSHA256");
    }
    @Bean JwtEncoder jwtEncoder(SecretKey key) { return new NimbusJwtEncoder(new ImmutableSecret<>(key)); }
    @Bean JwtDecoder jwtDecoder(SecretKey key) {
        var decoder = NimbusJwtDecoder.withSecretKey(key).macAlgorithm(MacAlgorithm.HS256).build();
        decoder.setJwtValidator(JwtValidators.createDefaultWithIssuer("tomato"));
        return decoder;
    }
}
