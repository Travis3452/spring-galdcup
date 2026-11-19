package com.example.galdcup.board.post;

import com.example.galdcup.board.post.redis.PostRedisManager;
import com.example.galdcup.board.post.response.PostDto;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

class PostDetailCacheTests {
    @Test
    @SuppressWarnings("unchecked")
    void detailUsesTheSameKeyForSavingReadingAndInvalidation() {
        RedisTemplate<String, Object> template = mock(RedisTemplate.class);
        ValueOperations<String, Object> values = mock(ValueOperations.class);
        when(template.opsForValue()).thenReturn(values);
        var manager = new PostRedisManager(template, mock(StringRedisTemplate.class));
        var post = PostDto.builder().id(42L).build();
        String key = "galdcup:posts:detail:42";
        when(values.get(key)).thenReturn(post);

        manager.savePostDetail(post);
        assertEquals(post, manager.getPostDetail(42L).orElseThrow());
        manager.deletePostDetailCache(42L);

        verify(values).set(key, post, Duration.ofMinutes(10));
        verify(values).get(key);
        verify(template).delete(key);
    }
}
