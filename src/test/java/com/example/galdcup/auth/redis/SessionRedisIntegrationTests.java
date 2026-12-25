package com.example.galdcup.auth.redis;

import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.authentication.BadCredentialsException;

import java.util.concurrent.ThreadLocalRandom;

import static org.junit.jupiter.api.Assertions.*;

@Tag("redis-integration")
@EnabledIfEnvironmentVariable(named = "GALDCUP_VOTE_TEST_REDIS_PORT", matches = "[0-9]+")
class SessionRedisIntegrationTests {
    private LettuceConnectionFactory factory;
    private RefreshTokenRedisManager sessions;
    private final long user = ThreadLocalRandom.current().nextLong(1_000_000_000_000L, Long.MAX_VALUE);

    @BeforeEach
    void setUp() {
        int port = Integer.parseInt(System.getenv("GALDCUP_VOTE_TEST_REDIS_PORT"));
        assertTrue(port > 1024 && port <= 65535 && port != 6379);
        factory = new LettuceConnectionFactory("127.0.0.1", port);
        factory.afterPropertiesSet();
        sessions = new RefreshTokenRedisManager(new StringRedisTemplate(factory));
        sessions.saveRefreshToken(user, "one", "original", 60);
    }

    @AfterEach
    void cleanUp() {
        try {
            if (sessions != null) sessions.revokeAll(user);
        } finally {
            if (factory != null) factory.destroy();
        }
    }

    @Test
    void logoutBeforeRotationPreventsSessionResurrection() {
        sessions.validateRefreshToken(user, "one", "original");
        sessions.logout(user, "one");
        assertThrows(BadCredentialsException.class,
                () -> sessions.rotate(user, "one", "original", "new", 60));
        assertFalse(sessions.isActive(user, "one"));
    }

    @Test
    void logoutAfterRotationRevokesTheSessionAndRejectsReplay() {
        sessions.rotate(user, "one", "original", "new", 60);
        sessions.validateRefreshToken(user, "one", "new");
        assertThrows(BadCredentialsException.class,
                () -> sessions.rotate(user, "one", "original", "replayed", 60));
        sessions.logout(user, "one");
        assertFalse(sessions.isActive(user, "one"));
        assertThrows(BadCredentialsException.class, () -> sessions.validateRefreshToken(user, "one", "new"));
    }

    @Test
    void delayedLogoutCannotDeleteANewLogin() {
        sessions.saveRefreshToken(user, "two", "replacement", 60);
        sessions.logout(user, "one");
        assertFalse(sessions.isActive(user, "one"));
        assertTrue(sessions.isActive(user, "two"));
        sessions.validateRefreshToken(user, "two", "replacement");
    }
}
