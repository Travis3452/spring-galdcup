package com.example.galdcup.gemini;

import com.example.galdcup.board.board.domain.Board;
import com.example.galdcup.board.board.domain.BoardRepository;
import com.example.galdcup.board.board.validator.BoardValidator;
import com.example.galdcup.board.policy.domain.BoardManagerRequestRepository;
import com.example.galdcup.board.policy.domain.BoardPolicy;
import com.example.galdcup.common.client.GeminiJsonClient;
import com.example.galdcup.common.prompt.PromptTemplates;
import com.example.galdcup.gemini.response.VoteSessionContextResponse;
import com.example.galdcup.user.domain.User;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class GeminiServiceTests {
    private final BoardRepository boards = mock(BoardRepository.class);
    private final GeminiJsonClient client = mock(GeminiJsonClient.class);
    private final PromptTemplates prompts = mock(PromptTemplates.class);
    private final GeminiService service = new GeminiService(client, prompts,
            new BoardValidator(boards, mock(BoardManagerRequestRepository.class)));

    @BeforeEach
    void setUp() {
        var owner = User.builder().id(7L).build();
        var assistant = User.builder().id(8L).build();
        var policy = BoardPolicy.builder().boardManager(owner).subManagers(List.of(assistant)).build();
        var board = Board.builder().id(10L).topic("topic").boardPolicy(policy).build();
        when(boards.findBoardWithFullPolicyByBoardId(10L)).thenReturn(Optional.of(board));
    }

    @Test
    void ordinaryUserAndSubManagerCannotTriggerGeneration() {
        assertThrows(AccessDeniedException.class, () -> service.getRecommendation(10L, 9L));
        assertThrows(AccessDeniedException.class, () -> service.getRecommendation(10L, 8L));
        verifyNoInteractions(prompts, client);
    }

    @Test
    void missingBoardCannotTriggerGeneration() {
        assertThrows(IllegalArgumentException.class, () -> service.getRecommendation(11L, 7L));
        verifyNoInteractions(prompts, client);
    }

    @Test
    void boardManagerCanRequestOneRecommendation() {
        var response = new VoteSessionContextResponse("topic", "description", List.of("A", "B"));
        when(prompts.render(eq("vote-recommendation"), anyMap())).thenReturn("prompt");
        when(client.generate(null, "prompt", VoteSessionContextResponse.class, 0.8F)).thenReturn(response);

        assertSame(response, service.getRecommendation(10L, 7L));
        verify(client).generate(null, "prompt", VoteSessionContextResponse.class, 0.8F);
    }
}
