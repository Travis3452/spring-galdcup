package com.example.galdcup.common.config;

import io.lettuce.core.RedisClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.connection.RedisStandaloneConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.repository.configuration.EnableRedisRepositories;

/**
 * Redis 기반 인프라 구축 및 데이터 접근 설정
 */
@Configuration
@EnableRedisRepositories
public class RedisConfig {

    @Value("${spring.data.redis.host}")
    private String host;

    @Value("${spring.data.redis.port}")
    private int port;

    @Value("${spring.data.redis.password}")
    private String password;

    /** Lettuce 라이브러리를 이용한 Redis 연결 팩토리 생성 */
    @Bean
    public RedisConnectionFactory redisConnectionFactory() {
        RedisStandaloneConfiguration redisConfig = new RedisStandaloneConfiguration(host, port);
        redisConfig.setPassword(password);
        return new LettuceConnectionFactory(redisConfig);
    }

    /** Bucket4j-redis 확장에서 요구하는 Redis 연결 클라이언트 생성 */
    @Bean
    public RedisClient redisClient() { return RedisClient.create(String.format("redis://%s:%d", host, port)); }

    /** 모든 값은 문자열로 저장하고 JSON 캐시는 조회 시 DTO 타입을 지정한다. */
    @Bean(name = {"redisTemplate", "stringRedisTemplate"})
    public StringRedisTemplate redisTemplate(RedisConnectionFactory connectionFactory) {
        return new StringRedisTemplate(connectionFactory);
    }
}
