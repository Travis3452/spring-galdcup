package com.example.galdcup.auth;

import com.example.galdcup.auth.redis.RefreshTokenRedisManager;
import com.example.galdcup.common.client.GoogleOAuthClient;
import com.example.galdcup.common.security.JwtTokenProvider;
import com.example.galdcup.user.UserService;
import com.example.galdcup.user.domain.User;
import com.example.galdcup.user.validator.UserValidator;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.BadCredentialsException;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.*;

class AuthServiceTests {

    private final UserService userService = mock(UserService.class);
    private final RefreshTokenRedisManager tokens = mock(RefreshTokenRedisManager.class);
    private final JwtTokenProvider provider = new JwtTokenProvider(
            "test-only-signing-key-0123456789abcdef0123456789abcdef0123456789", 3600000L, 7, tokens);
    private final GoogleOAuthClient googleClient = mock(GoogleOAuthClient.class);
    private final UserValidator userValidator = mock(UserValidator.class);
    private final AuthService service = new AuthService(
            userService, provider, googleClient, tokens, userValidator);

    @Test
    void accessTokenIsRejectedBeforeAnySessionOrUserLookup() {
        String token = provider.createAccessToken(1L, List.of("USER"), "test-session");

        assertThrows(BadCredentialsException.class, () -> service.refreshTokens(token));

        verifyNoInteractions(tokens, userValidator, userService, googleClient);
    }

    @Test
    void revokedRefreshTokenCannotIssueNewTokens() {
        String token = provider.createRefreshToken(1L, "test-session");
        doThrow(new BadCredentialsException("revoked"))
                .when(tokens).validateRefreshToken(1L, "test-session", token);

        assertThrows(BadCredentialsException.class, () -> service.refreshTokens(token));

        verify(tokens).validateRefreshToken(1L, "test-session", token);
        verifyNoMoreInteractions(tokens);
        verifyNoInteractions(userValidator, userService, googleClient);
    }

    @Test
    void registeredRefreshTokenIssuesCorrectlyTypedTokens() {
        String token = provider.createRefreshToken(1L, "test-session");
        User user = User.builder().id(1L).role(User.Role.USER).build();
        when(userValidator.findByIdOrThrow(1L)).thenReturn(user);

        when(tokens.isActive(1L, "test-session")).thenReturn(true);
        var result = service.refreshTokens(token);

        assertEquals("1", provider.getAccessAuthentication(result.authResponse().accessToken()).getName());
        assertEquals(1L, provider.getRefreshSession(result.refreshToken()).userId());
        var order = inOrder(tokens, userValidator);
        order.verify(tokens).validateRefreshToken(1L, "test-session", token);
        order.verify(userValidator).findByIdOrThrow(1L);
        order.verify(tokens).rotate(1L, "test-session", token, result.refreshToken(), 604800L);
        org.junit.jupiter.api.Assertions.assertNotEquals(token, result.refreshToken());
    }

    @Test
    void logoutWithExpiredAccessUsesSignedCookieAndClearsIt() {
        var controller = new AuthController(service);
        var response = controller.logout(null, provider.createRefreshToken(1L, "session"));
        verify(tokens).logout(1L, "session");
        assertEquals(204, response.getStatusCode().value());
        org.junit.jupiter.api.Assertions.assertTrue(response.getHeaders().getFirst("Set-Cookie").contains("Max-Age=0"));
    }

    @Test
    void missingInvalidOrWrongPurposeCookieCannotDeleteASession() {
        service.logout(null, null);
        service.logout(null, "malformed");
        service.logout(null, provider.createAccessToken(1L, List.of("USER"), "test-session"));
        verifyNoInteractions(tokens);
    }

    @Test
    void authenticatedLogoutTargetsOnlyTheAuthenticatedSession() {
        var user = User.builder().id(1L).role(User.Role.USER).build();
        service.logout(new com.example.galdcup.common.security.CustomUserDetails(user, "one"),
                provider.createRefreshToken(2L, "two"));
        verify(tokens).logout(1L, "one");
        verifyNoMoreInteractions(tokens);
    }
}
