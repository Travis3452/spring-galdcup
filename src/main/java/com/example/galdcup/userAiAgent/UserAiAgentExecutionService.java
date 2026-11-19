package com.example.galdcup.userAiAgent;

import com.example.galdcup.common.util.ApiKeyEncryptor;
import com.example.galdcup.userAiAgent.domain.AgentMode;
import com.example.galdcup.userAiAgent.domain.UserAiAgent;
import com.example.galdcup.userAiAgent.domain.UserAiAgentRepository;
import com.example.galdcup.userAiAgent.redis.UserAiAgentRedisManager;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Slf4j
public class UserAiAgentExecutionService {

    private final ApiKeyEncryptor apiKeyEncryptor;
    private final UserAiAgentRedisManager redisManager;
    private final UserAiAgentExecutor agentExecutor;
    private final UserAiAgentRepository agentRepository;

    @Transactional
    public void execute(UserAiAgent agent) {
        Long agentId = agent.getId();

        // 여러 인스턴스가 같은 에이전트를 선택해도 잠금 획득 후 쿨다운을 다시 확인한다.
        UserAiAgent current = agentRepository.findByIdForCommentUpdate(agentId).orElse(null);
        if (current == null || !current.isActive() || current.isExpired()
                || redisManager.isCooldownActive(agentId)) {
            return;
        }

        try {
            String rawApiKey = apiKeyEncryptor.decrypt(current.getEncryptedApiKey());

            if (current.getAgentMode() == AgentMode.POST) {
                agentExecutor.executePostCreation(current, rawApiKey);
            } else if (current.getAgentMode() == AgentMode.COMMENT) {
                agentExecutor.executeCommentCreation(current, rawApiKey);
            }

            long ttlSeconds = (long) current.getIntervalMinutes() * 60;
            redisManager.setCooldown(agentId, ttlSeconds);

        } catch (Exception e) {
            log.error("AI 용병 실행 실패 (agentId: {}, mode: {}): {}",
                    agentId, current.getAgentMode(), e.getMessage(), e);

            redisManager.setCooldown(agentId, 300L);
        }
    }
}
