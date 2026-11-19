package com.example.galdcup.board.board.validator;
import com.example.galdcup.board.policy.domain.BoardManagerRequestRepository;
import com.example.galdcup.board.policy.domain.BoardManagerRequest;
import com.example.galdcup.board.policy.domain.BoardPolicy;

import com.example.galdcup.board.board.domain.*;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Component;

/**
 * 게시판 관련 비즈니스 규칙 및 권한의 유효성을 검증하는 컴포넌트.
 */
@Component
@RequiredArgsConstructor
public class BoardValidator {

    private final BoardRepository boardRepository;
    private final BoardManagerRequestRepository boardManagerRequestRepository;

    /** 같은 게시판의 투표 생성 검사와 저장을 트랜잭션 종료까지 직렬화한다. */
    public void lockForVoteCreation(Long boardId) {
        boardRepository.lockForVoteCreation(boardId)
                .orElseThrow(() -> new IllegalArgumentException("존재하지 않는 게시판입니다."));
    }

    /** 기본 조회 */
    public Board findByIdOrThrow(Long boardId) {
        return boardRepository.findById(boardId)
                .orElseThrow(() -> new IllegalArgumentException("존재하지 않는 게시판입니다."));
    }

    /** OPEN 상태인 게시판을 조회하며, 아닐 경우 예외 발생 */
    public Board findActiveBoardByIdOrThrow(Long boardId) {
        Board board = this.findByIdOrThrow(boardId);

        if (board.getStatus() != Board.Status.OPEN) {
            throw new IllegalStateException("현재 폐쇄된 게시판입니다.");
        }

        return board;
    }

    /** 게시판 정책까지 통합 조회 */
    public Board findBoardWithFullPolicyOrThrow(Long boardId) {
        return boardRepository.findBoardWithFullPolicyByBoardId(boardId)
                .orElseThrow(() -> new IllegalArgumentException("게시판 정보를 불러올 수 없습니다."));
    }

    /** 관리자/서브관리자 통합 권한 확인 */
    public Board requireBoardManagementAccess(Long boardId, Long userId) {
        Board board = this.findBoardWithFullPolicyOrThrow(boardId);
        BoardPolicy policy = board.getBoardPolicy();

        if (!policy.isAnyManager(userId)) {
            throw new AccessDeniedException("해당 게시판의 관리 권한이 필요합니다.");
        }
        return board;
    }

    /** 게시판 관리자 권한 확인 */
    public Board requireBoardManagerAccess(Long boardId, Long userId) {
        Board board = this.findBoardWithFullPolicyOrThrow(boardId);
        if (!board.getBoardPolicy().isBoardManager(userId)) {
            throw new AccessDeniedException("해당 게시판의 관리자 권한이 필요합니다.");
        }
        return board;
    }

    public void validateNoPendingRequest(Long applicantId, Long boardId) {
        if (boardManagerRequestRepository.existsByApplicantIdAndBoardIdAndStatus(
                applicantId, boardId, BoardManagerRequest.Status.PENDING)) {
            throw new IllegalStateException("이미 처리를 기다리고 있는 신청 내역이 있습니다.");
        }
    }

    public Board findDetailByIdOrThrow(Long boardId) {
        return boardRepository.findDetailById(boardId)
                .orElseThrow(() -> new IllegalArgumentException("게시판을 찾을 수 없습니다."));
    }
}
