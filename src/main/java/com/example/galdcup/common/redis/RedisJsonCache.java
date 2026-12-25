package com.example.galdcup.common.redis;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.ScanOptions;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JavaType;
import tools.jackson.databind.cfg.DateTimeFeature;
import tools.jackson.databind.json.JsonMapper;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Optional;

@Slf4j
@Component
@RequiredArgsConstructor
public class RedisJsonCache {
    // 이전 @class 형식과 섞이지 않도록 TTL이 있는 JSON 캐시만 분리한다.
    private static final String PREFIX = "json:v2:";
    private final StringRedisTemplate redis;
    private final JsonMapper mapper = JsonMapper.builder()
            .disable(DateTimeFeature.WRITE_DATES_AS_TIMESTAMPS)
            .disable(DateTimeFeature.ADJUST_DATES_TO_CONTEXT_TIME_ZONE)
            .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .build();

    public <T> Optional<T> get(String key, Class<T> type) {
        return read(key, mapper.constructType(type));
    }

    public <T> Optional<CachedPageResponse<T>> getPage(String key, Class<T> elementType) {
        return read(key, mapper.getTypeFactory().constructParametricType(CachedPageResponse.class, elementType));
    }

    private <T> Optional<T> read(String key, JavaType type) {
        String json = redis.opsForValue().get(PREFIX + key);
        if (json == null) return Optional.empty();
        try {
            return Optional.ofNullable(mapper.readValue(json, type));
        } catch (JacksonException e) {
            log.warn("캐시 형식이 올바르지 않아 무시합니다. key={}", key);
            return Optional.empty();
        }
    }

    public void set(String key, Object value, Duration ttl) {
        redis.opsForValue().set(PREFIX + key, mapper.writeValueAsString(value), ttl);
    }

    public void delete(String key) {
        redis.unlink(PREFIX + key);
    }

    public void deleteByPrefix(String prefix) {
        var options = ScanOptions.scanOptions().match(PREFIX + prefix + "*").count(100).build();
        var keys = new ArrayList<String>(100);
        try (var cursor = redis.scan(options)) {
            while (cursor.hasNext()) {
                keys.add(cursor.next());
                if (keys.size() == 100) {
                    redis.unlink(keys);
                    keys.clear();
                }
            }
        }
        if (!keys.isEmpty()) redis.unlink(keys);
    }
}
