package com.example.galdcup.common.security;

import com.example.galdcup.auth.redis.RefreshTokenRedisManager;

import static org.mockito.Mockito.*;

public final class TestSessions {
    private TestSessions() {}

    public static RefreshTokenRedisManager active() {
        var sessions = mock(RefreshTokenRedisManager.class);
        when(sessions.isActive(anyLong(), eq("test-session"))).thenReturn(true);
        return sessions;
    }
}
