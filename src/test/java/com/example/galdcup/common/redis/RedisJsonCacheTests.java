package com.example.galdcup.common.redis;

import com.example.galdcup.board.board.response.BoardDetailResponse;
import com.example.galdcup.board.board.response.BoardDto;
import com.example.galdcup.board.board.response.BoardListResponse;
import com.example.galdcup.board.policy.response.BoardPolicyDto;
import com.example.galdcup.board.post.response.PostDto;
import com.example.galdcup.board.vote.response.VoteOptionDto;
import com.example.galdcup.board.voteSession.response.VoteSessionDto;
import com.example.galdcup.gemini.response.OpinionAnalysisResponse;
import com.example.galdcup.user.response.UserDto;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class RedisJsonCacheTests {
    private final StringRedisTemplate redis = mock(StringRedisTemplate.class);
    private final RedisJsonCache cache = new RedisJsonCache(redis);
    private final Map<String, String> storage = new HashMap<>();
    private final Duration ttl = Duration.ofMinutes(5);
    private final OffsetDateTime date = OffsetDateTime.parse("2026-12-25T12:00:00+09:00");

    @BeforeEach
    @SuppressWarnings("unchecked")
    void storeSerializedStrings() {
        ValueOperations<String, String> values = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(values);
        doAnswer(call -> storage.put(call.getArgument(0), call.getArgument(1)))
                .when(values).set(anyString(), anyString(), eq(ttl));
        when(values.get(anyString())).thenAnswer(call -> storage.get(call.getArgument(0)));
    }

    @Test
    void nestedResponsesKeepTheirDeclaredTypesWithoutClassNames() {
        var board = BoardDto.builder().id(1L).createdAt(date).build();
        var manager = new UserDto(7L, "manager", "MANAGER");
        var policy = new BoardPolicyDto(manager, List.of(manager), 3);
        var detail = new BoardDetailResponse(board, policy, List.of());
        cache.set("detail", detail, ttl);
        cache.set("list", new BoardListResponse(List.of(board)), ttl);
        cache.set("analysis", OpinionAnalysisResponse.defaultResponse(List.of("A", "B")), ttl);
        assertEquals(detail, cache.get("detail", BoardDetailResponse.class).orElseThrow());
        assertEquals(List.of(board), cache.get("list", BoardListResponse.class).orElseThrow().getBoardDtos());
        assertEquals("A", cache.get("analysis", OpinionAnalysisResponse.class).orElseThrow().getResults().get(0).getLabel());
        storage.values().forEach(json -> assertFalse(json.contains("@class")));
    }

    @Test
    void pagesRestoreRecordsAndNestedOptions() {
        var post = PostDto.builder().id(42L).createdAt(date).build();
        var session = VoteSessionDto.builder().id(3L).startTime(date).endTime(date.plusDays(1))
                .options(List.of(new VoteOptionDto("A", null, 4L))).build();
        cache.set("post", post, ttl);
        cache.set("session", session, ttl);
        assertEquals(post, cache.get("post", PostDto.class).orElseThrow());
        assertEquals(session, cache.get("session", VoteSessionDto.class).orElseThrow());
        roundTripPage(post, PostDto.class);
        roundTripPage(session, VoteSessionDto.class);
        roundTripPage(BoardDto.builder().id(1L).build(), BoardDto.class);
    }

    private <T> void roundTripPage(T item, Class<T> type) {
        var page = CachedPageResponse.of(new PageImpl<>(List.of(item)));
        cache.set("page", page, ttl);
        assertEquals(page, cache.getPage("page", type).orElseThrow());
    }

    @Test
    void invalidJsonOrClassHintsAreCacheMisses() {
        storage.put("json:v2:post", "{\"@class\":\"java.util.HashMap\",\"id\":42}");
        storage.put("json:v2:page", "{\"content\":[{\"@class\":\"other.Type\"}]}");
        storage.put("json:v2:bad", "{");
        storage.put("legacy", "{\"id\":42}");
        assertTrue(cache.get("post", PostDto.class).isEmpty());
        assertTrue(cache.getPage("page", PostDto.class).isEmpty());
        assertTrue(cache.get("bad", BoardDto.class).isEmpty());
        assertTrue(cache.get("legacy", PostDto.class).isEmpty());
    }
}
