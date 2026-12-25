package com.example.galdcup.board.post;

import com.example.galdcup.board.post.redis.PostRedisManager;
import com.example.galdcup.board.post.response.PostDto;
import org.junit.jupiter.api.Test;
import com.example.galdcup.common.redis.RedisJsonCache;
import org.springframework.data.redis.core.StringRedisTemplate;
import java.util.Optional;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

class PostDetailCacheTests {
    @Test
    void detailUsesTheSameKeyForSavingReadingAndInvalidation() {
        var values = mock(RedisJsonCache.class);
        var manager = new PostRedisManager(values, mock(StringRedisTemplate.class));
        var post = PostDto.builder().id(42L).build();
        String key = "galdcup:posts:detail:42";
        when(values.get(key, PostDto.class)).thenReturn(Optional.of(post));

        manager.savePostDetail(post);
        assertEquals(post, manager.getPostDetail(42L).orElseThrow());
        manager.deletePostDetailCache(42L);

        verify(values).set(key, post, Duration.ofMinutes(10));
        verify(values).get(key, PostDto.class);
        verify(values).delete(key);
    }
}
