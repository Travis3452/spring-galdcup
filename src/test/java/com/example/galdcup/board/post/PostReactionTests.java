package com.example.galdcup.board.post;

import com.example.galdcup.board.ban.BoardWriteGuard;
import com.example.galdcup.board.board.domain.Board;
import com.example.galdcup.board.board.validator.BoardValidator;
import com.example.galdcup.board.post.domain.Post;
import com.example.galdcup.board.post.domain.PostReaction;
import com.example.galdcup.board.post.domain.PostReactionRepository;
import com.example.galdcup.board.post.domain.PostRepository;
import com.example.galdcup.board.post.redis.PostRedisManager;
import com.example.galdcup.board.post.validator.PostValidator;
import com.example.galdcup.board.postCategory.validator.PostCategoryValidator;
import com.example.galdcup.user.domain.User;
import com.example.galdcup.user.validator.UserValidator;
import org.junit.jupiter.api.Test;
import org.owasp.html.PolicyFactory;
import org.springframework.context.ApplicationEventPublisher;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.*;

class PostReactionTests {
    private final PostRepository posts = mock(PostRepository.class);
    private final PostReactionRepository reactions = mock(PostReactionRepository.class);
    private final PostValidator postValidator = mock(PostValidator.class);
    private final UserValidator userValidator = mock(UserValidator.class);
    private final PostService service = new PostService(posts, mock(PostRedisManager.class),
            mock(ApplicationEventPublisher.class), mock(BoardValidator.class), postValidator,
            mock(PostCategoryValidator.class), mock(PolicyFactory.class), userValidator,
            mock(BoardWriteGuard.class), reactions);
    private final Post post = Post.builder().id(1L).board(Board.builder().id(2L).build()).build();
    private final User user = User.builder().id(3L).build();

    private void prepare() {
        when(postValidator.findByIdOrThrow(1L)).thenReturn(post);
        when(userValidator.findByIdOrThrow(3L)).thenReturn(user);
    }

    @Test
    void eachReactionTypeUsesItsOwnAtomicCounterUpdate() {
        prepare();
        service.addReaction(1L, 3L, PostReaction.ReactionType.LIKE);
        service.addReaction(1L, 3L, PostReaction.ReactionType.DISLIKE);

        verify(reactions, times(2)).save(any(PostReaction.class));
        verify(posts).incrementLikeCount(1L);
        verify(posts).incrementDislikeCount(1L);
    }

    @Test
    void existingReactionDoesNotChangeCounters() {
        prepare();
        when(reactions.findByPostAndUser(post, user)).thenReturn(Optional.of(mock(PostReaction.class)));

        assertThrows(IllegalStateException.class,
                () -> service.addReaction(1L, 3L, PostReaction.ReactionType.LIKE));
        verify(reactions, never()).save(any());
        verifyNoInteractions(posts);
    }
}
