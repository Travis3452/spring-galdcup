package com.example.galdcup.board.post.redis;

import com.example.galdcup.board.post.response.PostDto;
import com.example.galdcup.common.redis.CachedPageResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Pageable;
import org.springframework.data.redis.core.Cursor;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.ScanOptions;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.*;

@Slf4j
@Component
@RequiredArgsConstructor
public class PostRedisManager {

    private final RedisTemplate<String, Object> redisTemplate;
    private final StringRedisTemplate stringRedisTemplate;

    private static final String POST_KEY_PREFIX = "galdcup:posts:";
    private static final String DETAIL_KEY_PREFIX = POST_KEY_PREFIX + "detail:";
    private static final String LIST_KEY_PREFIX = POST_KEY_PREFIX + "list:";
    private static final String VIEW_KEY_PREFIX =  POST_KEY_PREFIX + "view:";

    private static final Duration DETAIL_TTL = Duration.ofMinutes(10);
    private static final Duration LIST_TTL = Duration.ofMinutes(1);
    private static final int MAX_CACHE_PAGE = 5;

    /**
     * 게시글 상세 조회
     */
    public Optional<PostDto> getPostDetail(Long postId) {
        PostDto optionalPostDto = (PostDto) redisTemplate.opsForValue().get(DETAIL_KEY_PREFIX + postId);
        return Optional.ofNullable(optionalPostDto);
    }

    /**
     * 게시글 목록 캐시 조회 (상위 5페이지만)
     */
    public Optional<CachedPageResponse<PostDto>> getPostPage(Long boardId, Long categoryId, Long threshold, Pageable pageable) {
        if (pageable.getPageNumber() >= MAX_CACHE_PAGE) {
            return Optional.empty();
        }

        String key = generateListKey(boardId, categoryId, threshold, pageable);
        try {
            CachedPageResponse<PostDto> cached = (CachedPageResponse<PostDto>) redisTemplate.opsForValue().get(key);
            return Optional.ofNullable(cached);
        } catch (Exception e) {
            log.error("Redis 조회 중 에러 발생: {}", e.getMessage());
            return Optional.empty();
        }
    }

    /**
     * 게시글 상세 캐시 저장
     */
    public void savePostDetail(PostDto postDto) {
        String key = DETAIL_KEY_PREFIX + postDto.id();
        redisTemplate.opsForValue().set(key, postDto, DETAIL_TTL);
    }

    /**
     * 게시글 목록 캐시 저장
     */
    public void savePostList(Long boardId, Long categoryId, Long threshold, Pageable pageable, CachedPageResponse<PostDto> response) {
        if (pageable.getPageNumber() >= MAX_CACHE_PAGE) {
            return;
        }

        String key = generateListKey(boardId, categoryId, threshold, pageable);
        redisTemplate.opsForValue().set(key, response, LIST_TTL);
    }

    /**
     * 해당 게시판의 모든 목록 캐시 삭제
     */
    public void deletePostListCache(Long boardId) {
        String pattern = LIST_KEY_PREFIX + boardId + ":*";
        Set<String> keys = redisTemplate.keys(pattern);
        if (keys != null && !keys.isEmpty()) {
            redisTemplate.unlink(keys);
            log.info("🗑️ [Async Cache Delete] Board: {}, Count: {}", boardId, keys.size());
        }
    }

    /**
     * 게시글 조회수 증가
     */
    public void incrementViewCount(Long postId) {
        String key = VIEW_KEY_PREFIX + postId;
        stringRedisTemplate.opsForValue().increment(key);
    }

    /**
     * 게시글 조회수 캐시 삭제
     */
    public void deleteViewCache(Long postId) {
        redisTemplate.delete(VIEW_KEY_PREFIX + postId);
    }

    /**
     * 게시글 상세 캐시 삭제
     */
    public void deletePostDetailCache(Long postId) { redisTemplate.delete(DETAIL_KEY_PREFIX + postId); }

    private String generateListKey(Long boardId, Long categoryId, Long threshold, Pageable pageable) {
        String cat = (categoryId == null) ? "all" : categoryId.toString();
        String type = (threshold == null) ? "normal" : "popular";
        return String.format("%s%d:%s:%s:%d:%d",
                LIST_KEY_PREFIX, boardId, cat, type, pageable.getPageNumber(), pageable.getPageSize());
    }

    /**
     * 동기화할 조회수가 존재하는 게시글 ID를 조회
     */
    public List<Long> findPendingViewPostIds() {
        ScanOptions options = ScanOptions.scanOptions()
                .match(VIEW_KEY_PREFIX + "*")
                .count(100)
                .build();

        Set<Long> postIds = new LinkedHashSet<>();

        try (Cursor<String> cursor = stringRedisTemplate.scan(options)) {
            while (cursor.hasNext()) {
                String key = cursor.next();

                Long postId = Long.valueOf(
                        key.substring(VIEW_KEY_PREFIX.length())
                );

                postIds.add(postId);
            }
        }

        return new ArrayList<>(postIds);
    }

    /**
     * 누적 조회수를 가져오면서 Redis에서 제거
     */
    public Long takeViewCount(Long postId) {
        String key = VIEW_KEY_PREFIX + postId;
        String value = stringRedisTemplate.opsForValue().getAndDelete(key);

        return value == null ? null : Long.valueOf(value);
    }

    /**
     * DB 반영에 실패한 조회수를 기존 누적 값에 더해 복원
     */
    public void restoreViewCount(Long postId, long viewCount) {
        String key = VIEW_KEY_PREFIX + postId;
        stringRedisTemplate.opsForValue().increment(key, viewCount);
    }
}
