package com.example.galdcup.common.redis;

import com.example.galdcup.auth.redis.RefreshTokenRedisManager;
import com.example.galdcup.board.post.redis.PostRedisManager;
import com.example.galdcup.board.post.response.PostDto;
import com.example.galdcup.common.config.RedisConfig;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.core.env.MapPropertySource;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

import static org.junit.jupiter.api.Assertions.*;

@Tag("redis-integration")
@EnabledIfEnvironmentVariable(named = "GALDCUP_VOTE_TEST_REDIS_PORT", matches = "[0-9]+")
class RedisJsonCacheIntegrationTests {
    @Test
    void cacheAndSessionManagersUseTheSameStringTemplateWithSeparateKeys() {
        int port = Integer.parseInt(System.getenv("GALDCUP_VOTE_TEST_REDIS_PORT"));
        assertTrue(port > 1024 && port <= 65535 && port != 6379);
        try (var context = new AnnotationConfigApplicationContext()) {
            context.getEnvironment().getPropertySources().addFirst(new MapPropertySource("local", Map.of(
                    "spring.data.redis.host", "127.0.0.1", "spring.data.redis.port", port,
                    "spring.data.redis.password", "")));
            context.register(RedisConfig.class, RedisJsonCache.class, PostRedisManager.class, RefreshTokenRedisManager.class);
            context.refresh();
            assertSame(context.getBean("redisTemplate"), context.getBean(StringRedisTemplate.class));
            var posts = context.getBean(PostRedisManager.class);
            var sessions = context.getBean(RefreshTokenRedisManager.class);
            long id = ThreadLocalRandom.current().nextLong(1_000_000_000_000L, Long.MAX_VALUE);
            var post = PostDto.builder().id(id).title("test").build();
            var page = PageRequest.of(0, 10);
            try {
                sessions.saveRefreshToken(id, "session", "token", 60);
                posts.savePostDetail(post);
                posts.savePostList(id, null, null, page, CachedPageResponse.of(new PageImpl<>(List.of(post))));
                assertEquals(List.of(post), posts.getPostPage(id, null, null, page).orElseThrow().getContent());
                posts.deletePostListCache(id);
                assertTrue(posts.getPostPage(id, null, null, page).isEmpty());
                assertEquals(post, posts.getPostDetail(id).orElseThrow());
                posts.deletePostDetailCache(id);
                assertTrue(posts.getPostDetail(id).isEmpty());
                assertTrue(sessions.isActive(id, "session"));
            } finally {
                sessions.revokeAll(id);
                posts.deletePostListCache(id);
                posts.deletePostDetailCache(id);
            }
        }
    }
}
