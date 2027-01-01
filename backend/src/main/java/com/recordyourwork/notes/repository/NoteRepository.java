package com.recordyourwork.notes.repository;

import com.recordyourwork.notes.entity.Note;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface NoteRepository extends JpaRepository<Note, Long> {

    Optional<Note> findByNoteIdAndDeletedAtIsNull(Long noteId);

    Optional<Note> findByNoteUuidAndUserId(String noteUuid, Long userId);

    List<Note> findByActivityIdAndUserIdAndDeletedAtIsNullOrderByCreatedAtAsc(Long activityId, Long userId);

    @Query("""
            SELECT n FROM Note n
            WHERE n.userId = :userId
              AND n.deletedAt IS NULL
              AND (
                :query IS NULL
                OR LOWER(COALESCE(n.noteTitle, '')) LIKE LOWER(CONCAT('%', :query, '%'))
                OR LOWER(n.noteContent) LIKE LOWER(CONCAT('%', :query, '%'))
              )
            ORDER BY n.updatedAt DESC
            """)
    Page<Note> searchUserNotes(
            @Param("userId") Long userId,
            @Param("query") String query,
            Pageable pageable
    );

    @Query("""
            SELECT n FROM Note n
            WHERE n.userId = :userId
              AND (:since IS NULL OR n.updatedAt >= :since)
            ORDER BY n.updatedAt ASC
            """)
    List<Note> findChangedSince(@Param("userId") Long userId, @Param("since") Instant since);
}
