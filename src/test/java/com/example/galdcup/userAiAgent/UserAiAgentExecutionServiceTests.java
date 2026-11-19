package com.example.galdcup.userAiAgent;

import com.example.galdcup.common.util.ApiKeyEncryptor;
import com.example.galdcup.userAiAgent.domain.AgentMode;
import com.example.galdcup.userAiAgent.domain.UserAiAgent;
import com.example.galdcup.userAiAgent.domain.UserAiAgentRepository;
import com.example.galdcup.userAiAgent.redis.UserAiAgentRedisManager;
import org.junit.jupiter.api.Test;

import java.time.OffsetDateTime;
import java.util.Optional;

import static org.mockito.Mockito.*;

class UserAiAgentExecutionServiceTests {
    private final ApiKeyEncryptor encryptor = mock(ApiKeyEncryptor.class);
    private final UserAiAgentRedisManager redis = mock(UserAiAgentRedisManager.class);
    private final UserAiAgentExecutor executor = mock(UserAiAgentExecutor.class);
    private final UserAiAgentRepository agents = mock(UserAiAgentRepository.class);
    private final UserAiAgentExecutionService service =
            new UserAiAgentExecutionService(encryptor, redis, executor, agents);
    private final UserAiAgent current = UserAiAgent.builder().id(1L).isActive(true)
            .agentMode(AgentMode.POST).expiredAt(OffsetDateTime.now().plusHours(1))
            .encryptedApiKey("encrypted").intervalMinutes(30).build();

    @Test
    void reloadsAndLocksBeforeCheckingCooldownAndExecutesManagedAgent() {
        var stale = UserAiAgent.builder().id(1L).build();
        when(agents.findByIdForCommentUpdate(1L)).thenReturn(Optional.of(current));
        when(encryptor.decrypt("encrypted")).thenReturn("key");

        service.execute(stale);

        var order = inOrder(agents, redis, executor);
        order.verify(agents).findByIdForCommentUpdate(1L);
        order.verify(redis).isCooldownActive(1L);
        order.verify(executor).executePostCreation(current, "key");
        order.verify(redis).setCooldown(1L, 1800L);
    }

    @Test
    void skipsExecutionWhenAnotherInstanceSetCooldownWhileWaiting() {
        when(agents.findByIdForCommentUpdate(1L)).thenReturn(Optional.of(current));
        when(redis.isCooldownActive(1L)).thenReturn(true);

        service.execute(current);

        verifyNoInteractions(encryptor, executor);
        verify(redis, never()).setCooldown(anyLong(), anyLong());
    }
}
