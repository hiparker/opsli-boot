package org.opsli.plugins.security.authentication;

import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.AbstractAuthenticationToken;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class AuthenticationTokenTest {

    @Test
    void credentialsAloneCannotCreateTrustedTokens() {
        List<AbstractAuthenticationToken> tokens = List.of(
                new AfterAuthenticationToken("user", "secret"),
                new EmailCodeAuthenticationToken("user", "secret"),
                new EmailPasswordAuthenticationToken("user", "secret"),
                new MobileCodeAuthenticationToken("user", "secret"),
                new MobilePasswordAuthenticationToken("user", "secret"));

        for (var token : tokens) {
            assertFalse(token.isAuthenticated());
            assertTrue(token.getAuthorities().isEmpty());
            assertThrows(IllegalArgumentException.class, () -> token.setAuthenticated(true));
            token.eraseCredentials();
            assertNull(token.getCredentials());
        }
    }
}
