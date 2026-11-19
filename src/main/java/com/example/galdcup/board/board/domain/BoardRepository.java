package com.example.galdcup.board.board.domain;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface BoardRepository extends JpaRepository<Board, Long> {
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT b FROM Board b WHERE b.id = :id")
    Optional<Board> lockForModeration(@Param("id") Long id);

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT b FROM Board b WHERE b.id = :id")
    Optional<Board> lockForVoteCreation(@Param("id") Long id);

    List<Board> findByStatus(Board.Status status);
    Page<Board> findByStatus(Board.Status status, Pageable pageable);

    @Query("SELECT b FROM Board b " +
            "JOIN FETCH b.boardPolicy bp " +
            "LEFT JOIN FETCH bp.boardManager " +
            "LEFT JOIN FETCH bp.subManagers " +
            "WHERE b.id = :id")
    Optional<Board> findBoardWithFullPolicyByBoardId(@Param("id") Long boardId);

    @Modifying
    @Query("UPDATE Board b SET b.boardPolicy.boardManager.id = NULL WHERE b.boardPolicy.boardManager.id = :userId")
    void removeBoardManagerByUserId(@Param("userId") Long userId);

    @Query("SELECT b FROM Board b WHERE b.topic LIKE %:keyword%")
    Page<Board> searchBoards(@Param("keyword") String keyword, Pageable pageable);

    @Query("SELECT b FROM Board b " +
            "JOIN FETCH b.boardPolicy " +
            "LEFT JOIN FETCH b.postCategories " +
            "WHERE b.id = :id")
    Optional<Board> findDetailById(@Param("id") Long id);
}
