package com.example.galdcup.board.board.redis;

import com.example.galdcup.board.board.response.BoardDetailResponse;
import com.example.galdcup.board.board.response.BoardDto;
import com.example.galdcup.board.board.response.BoardListResponse;
import com.example.galdcup.common.redis.CachedPageResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import com.example.galdcup.common.redis.RedisJsonCache;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * 게시판 관련 데이터의 Redis 캐싱 및 실시간 통계(조회수) 관리를 담당합니다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class BoardRedisManager {

    private final RedisJsonCache cache;
    private final StringRedisTemplate stringRedisTemplate;

    /** Redis 키 구분자 */
    private static final String KEY_PREFIX = "galdcup:boards:";
    private static final String DETAIL_KEY = KEY_PREFIX + "detail:";
    private static final String LIST_KEY = KEY_PREFIX + "list:";
    private static final String BOARD_VIEWS_KEY = KEY_PREFIX + "views";
    private static final String LATEST_VERSION_KEY = LIST_KEY + "latest:version";

    /** Redis 데이터 유효 기간 */
    private static final Duration DETAIL_TTL = Duration.ofMinutes(5);
    private static final Duration LIST_TTL = Duration.ofMinutes(10);

    public Optional<List<BoardDto>> getBoardList(String type) {
        return cache.get(LIST_KEY + type, BoardListResponse.class).map(BoardListResponse::getBoardDtos);
    }

    public String getLatestVersion() {
        String version = stringRedisTemplate.opsForValue().get(LATEST_VERSION_KEY);
        return version == null ? "0" : version;
    }

    public Optional<CachedPageResponse<BoardDto>> getLatestPage(String version, Pageable pageable) {
        return cache.getPage(latestPageKey(version, pageable), BoardDto.class);
    }

    public void saveLatestPage(String version, Pageable pageable, CachedPageResponse<BoardDto> page) {
        cache.set(latestPageKey(version, pageable), page, LIST_TTL);
    }

    private String latestPageKey(String version, Pageable pageable) {
        String sort = Base64.getUrlEncoder().withoutPadding()
                .encodeToString(pageable.getSort().toString().getBytes(StandardCharsets.UTF_8));
        return LIST_KEY + "latest:v:" + version + ":s:" + pageable.getPageSize() + ":sort:" + sort;
    }

    /** 최신순 목록 캐시를 일괄 삭제합니다. */
    public void deleteBoardListCache() {
        stringRedisTemplate.opsForValue().increment(LATEST_VERSION_KEY);
    }

    public Optional<BoardDetailResponse> getBoardDetail(Long boardId) {
        return cache.get(DETAIL_KEY + boardId, BoardDetailResponse.class);
    }

    public void saveBoardDetail(Long boardId, BoardDetailResponse detail) {
        if (detail != null) {
            cache.set(DETAIL_KEY + boardId, detail, DETAIL_TTL);
        }
    }

    public void deleteBoardDetailCache(Long boardId) {
        cache.delete(DETAIL_KEY + boardId);
    }

    /**
     * Redis Sorted Set을 사용하여 게시판의 조회수를 1씩 증가시킵니다.
     * @implNote 이 점수는 실시간 게시판 랭킹 산출의 기준이 됩니다.
     */
    public void incrementViewCount(Long boardId) {
        try {
            // 기존 JSON 문자열 멤버와 같은 형식으로 저장해 배포 전 조회수와 합산한다.
            stringRedisTemplate.opsForZSet().incrementScore(BOARD_VIEWS_KEY, "\"" + boardId + "\"", 1);
        } catch (Exception e) {
            log.error("게시판 조회수 증가 처리 중 Redis 오류 발생 (ID: {}): {}", boardId, e.getMessage());
        }
    }

    public List<Long> getTopViewBoardIds(int limit) {
        if (limit <= 0) {
            return List.of();
        }

        Set<String> members = stringRedisTemplate.opsForZSet()
                .reverseRange(BOARD_VIEWS_KEY, 0, limit - 1);

        if (members == null || members.isEmpty()) {
            return List.of();
        }

        return members.stream()
                .map(value -> value.startsWith("\"") && value.endsWith("\"") && value.length() > 2
                        ? value.substring(1, value.length() - 1) : value)
                .map(Long::valueOf)
                .toList();
    }

    public void saveRanking(List<BoardDto> boardDtos) {
        cache.set(
                LIST_KEY + "ranking",
                new BoardListResponse(boardDtos),
                LIST_TTL
        );
    }

    public void resetViewCounts() {
        stringRedisTemplate.unlink(BOARD_VIEWS_KEY);
    }
}
