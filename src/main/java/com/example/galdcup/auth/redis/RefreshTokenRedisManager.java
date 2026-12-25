package com.example.galdcup.auth.redis;

import lombok.RequiredArgsConstructor;
import org.apache.commons.codec.digest.DigestUtils;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.List;

/**
 * 리프레시 토큰의 Redis 생명주기를 관리하는 매니저.
 */
@Component
@RequiredArgsConstructor
public class RefreshTokenRedisManager {

    private final RedisTemplate<String, String> redisTemplate;

    /** Redis 키 구분자 */
    private static final String REFRESH_TOKEN_PREFIX = "galdcup:auth:refresh-token:";

    // 갱신 중 로그아웃하거나 다시 로그인한 세션은 기존 요청이 덮어쓸 수 없다.
    private static final DefaultRedisScript<Long> ROTATE = new DefaultRedisScript<>("""
            if redis.call('GET', KEYS[1]) ~= ARGV[1] then return 0 end
            redis.call('SET', KEYS[1], ARGV[2], 'EX', ARGV[3])
            return 1
            """, Long.class);

    private static final DefaultRedisScript<Long> LOGOUT = new DefaultRedisScript<>("""
            local value = redis.call('GET', KEYS[1])
            if value and string.sub(value, 1, #ARGV[1]) == ARGV[1] then
                return redis.call('DEL', KEYS[1])
            end
            return 0
            """, Long.class);

    public boolean isActive(Long userId, String sessionId) {
        String value = redisTemplate.opsForValue().get(REFRESH_TOKEN_PREFIX + userId);
        return value != null && value.startsWith(sessionId + ":");
    }

    public void saveRefreshToken(Long userId, String sessionId, String token, long ttlSeconds) {
        redisTemplate.opsForValue().set(REFRESH_TOKEN_PREFIX + userId, storedValue(sessionId, token),
                Duration.ofSeconds(ttlSeconds));
    }

    public void validateRefreshToken(Long userId, String sessionId, String token) {
        String value = redisTemplate.opsForValue().get(REFRESH_TOKEN_PREFIX + userId);
        if (!storedValue(sessionId, token).equals(value)) {
            throw new BadCredentialsException("유효하지 않거나 만료된 리프레시 토큰입니다.");
        }
    }

    public void rotate(Long userId, String sessionId, String previousToken, String newToken, long ttlSeconds) {
        Long changed = redisTemplate.execute(ROTATE, List.of(REFRESH_TOKEN_PREFIX + userId),
                storedValue(sessionId, previousToken), storedValue(sessionId, newToken), Long.toString(ttlSeconds));
        if (!Long.valueOf(1).equals(changed)) {
            throw new BadCredentialsException("이미 갱신되었거나 종료된 세션입니다.");
        }
    }

    public void logout(Long userId, String sessionId) {
        redisTemplate.execute(LOGOUT, List.of(REFRESH_TOKEN_PREFIX + userId), sessionId + ":");
    }

    public void revokeAll(Long userId) {
        redisTemplate.delete(REFRESH_TOKEN_PREFIX + userId);
    }

    private String storedValue(String sessionId, String token) {
        return sessionId + ":" + DigestUtils.sha256Hex(token);
    }
}
