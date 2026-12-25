package com.example.galdcup.board.board;

import com.example.galdcup.board.board.domain.Board;
import com.example.galdcup.board.board.domain.BoardRepository;
import com.example.galdcup.board.board.event.BoardChangedEvent;
import com.example.galdcup.board.board.redis.BoardRedisManager;
import com.example.galdcup.board.board.request.BoardRequest;
import com.example.galdcup.board.board.response.BoardDto;
import com.example.galdcup.board.board.validator.BoardValidator;
import com.example.galdcup.common.redis.CachedPageResponse;
import com.example.galdcup.user.domain.User;
import com.example.galdcup.user.validator.UserValidator;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import com.example.galdcup.common.redis.RedisJsonCache;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class BoardPageCacheTests {
    @Test
    void cachedFirstPageKeepsTheDatabaseTotal() {
        var repository = mock(BoardRepository.class);
        var cache = mock(BoardRedisManager.class);
        var page = PageRequest.of(0, 1);
        var dto = BoardDto.builder().id(1L).build();
        var cached = CachedPageResponse.of(new PageImpl<>(List.of(dto), page, 10));
        when(cache.getLatestVersion()).thenReturn("3");
        when(cache.getLatestPage("3", page)).thenReturn(Optional.of(cached));
        var service = new BoardService(repository, mock(BoardValidator.class), mock(UserValidator.class),
                cache, mock(ApplicationEventPublisher.class));

        var result = service.findAll(page);

        assertEquals(10, result.getTotalElements());
        assertEquals(10, result.getTotalPages());
        verifyNoInteractions(repository);
    }

    @Test
    void newBoardPublishesCacheInvalidationEvent() {
        var repository = mock(BoardRepository.class);
        var users = mock(UserValidator.class);
        var events = mock(ApplicationEventPublisher.class);
        when(users.findByIdOrThrow(7L)).thenReturn(User.builder().id(7L).build());
        var service = new BoardService(repository, mock(BoardValidator.class), users,
                mock(BoardRedisManager.class), events);

        service.create(new BoardRequest.Create("topic", "description"), 7L);

        verify(events).publishEvent(any(BoardChangedEvent.class));
    }

    @Test
    void pageKeysDistinguishSizeAndSort() {
        var values = mock(RedisJsonCache.class);
        var cache = new BoardRedisManager(values, mock(StringRedisTemplate.class));
        var content = new CachedPageResponse<BoardDto>();

        cache.saveLatestPage("1", PageRequest.of(0, 10, Sort.by("topic")), content);
        cache.saveLatestPage("1", PageRequest.of(0, 20, Sort.by("topic")), content);
        cache.saveLatestPage("1", PageRequest.of(0, 10, Sort.by("createdAt")), content);

        var keys = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(values, times(3)).set(keys.capture(), eq(content), any());
        assertEquals(3, keys.getAllValues().stream().distinct().count());
    }
}
