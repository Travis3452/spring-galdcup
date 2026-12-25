package com.example.galdcup.auth;

import com.example.galdcup.auth.redis.RefreshTokenRedisManager;
import com.example.galdcup.auth.response.AuthDto;
import com.example.galdcup.common.client.GoogleOAuthClient;
import com.example.galdcup.common.security.CustomUserDetails;
import com.example.galdcup.common.security.JwtTokenProvider;
import com.example.galdcup.user.UserService;
import com.example.galdcup.user.domain.User;
import com.example.galdcup.user.validator.UserValidator;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class AuthService {

    private final UserService userService;
    private final JwtTokenProvider jwtTokenProvider;
    private final GoogleOAuthClient googleClient;
    private final RefreshTokenRedisManager refreshTokenRedisManager;
    private final UserValidator userValidator;

    @Value("${spring.security.oauth2.client.registration.google.redirect-uri}")
    private String googleRedirectUri;

    /**
     * 구글 OAuth 콜백 처리
     */
    public AuthDto handleGoogleCallback(String code) {
        var tokens = googleClient.exchangeCodeForToken(code, googleRedirectUri);
        var profile = googleClient.fetchUserProfile(tokens.accessToken());

        User user = userService.getOrCreateUser(profile.sub(), profile.email());

        return createTokens(user);
    }

    public AuthDto createTokens(User user) {
        String sessionId = UUID.randomUUID().toString();
        AuthDto result = issueTokens(user, sessionId);
        refreshTokenRedisManager.saveRefreshToken(user.getId(), sessionId,
                result.refreshToken(), result.refreshTokenMaxAge());
        return result;
    }

    private AuthDto issueTokens(User user, String sessionId) {
        String refresh = jwtTokenProvider.createRefreshToken(user.getId(), sessionId);
        String access = jwtTokenProvider.createAccessToken(user.getId(), List.of(user.getRole().name()), sessionId);
        return AuthDto.from(user, access, refresh, jwtTokenProvider.getRefreshTokenTTLSeconds());
    }

    public AuthDto refreshTokens(String token) {
        var session = jwtTokenProvider.getRefreshSession(token);
        refreshTokenRedisManager.validateRefreshToken(session.userId(), session.sessionId(), token);
        User user = userValidator.findByIdOrThrow(session.userId());
        AuthDto result = issueTokens(user, session.sessionId());
        refreshTokenRedisManager.rotate(user.getId(), session.sessionId(), token,
                result.refreshToken(), result.refreshTokenMaxAge());
        return result;
    }

    public void logout(CustomUserDetails user, String refreshToken) {
        if (user != null && user.getSessionId() != null) {
            refreshTokenRedisManager.logout(user.getId(), user.getSessionId());
            return;
        }
        if (refreshToken == null) return;

        try {
            var session = jwtTokenProvider.getRefreshSession(refreshToken);
            refreshTokenRedisManager.logout(session.userId(), session.sessionId());
        } catch (BadCredentialsException ignored) {
            // 만료되거나 잘못된 쿠키도 브라우저에서는 제거한다.
        }
    }

    /**
     * [테스트 전용] 이메일을 통한 즉석 로그인
     */
    public AuthDto loginByEmailForTest(String email) {
        String testSub = "test_sub_" + email.split("@")[0];
        User user = userService.getOrCreateUser(testSub, email);

        return createTokens(user);
    }
}
