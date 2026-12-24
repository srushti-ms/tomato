package com.tomato.auth.security;
import com.tomato.user.entity.Role;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;
class AuthPolicyTests {
    @Test void roleCodesAreExplicitAndInvalidCodesRejected() {
        assertThat(Role.fromCode(1)).isEqualTo(Role.CUSTOMER);
        assertThat(Role.fromCode(4)).isEqualTo(Role.ADMIN);
        assertThatThrownBy(() -> Role.fromCode(0)).isInstanceOf(IllegalArgumentException.class);
    }
    @Test void passwordPolicyChecksStrengthAndBcryptByteLimit() {
        assertThat(PasswordPolicy.isStrong("SecurePass123!")).isTrue();
        assertThat(PasswordPolicy.isStrong("weak")).isFalse();
        assertThat(PasswordPolicy.isStrong("Aa1!" + "é".repeat(35))).isFalse();
        assertThat(PasswordPolicy.isStrong(null)).isFalse();
    }
    @Test void normalizesEmail() {
        assertThat(EmailNormalizer.normalize(" User@Example.COM ")).isEqualTo("user@example.com");
    }
}
