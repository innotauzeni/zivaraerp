package com.elearning.reel.repository;

import com.elearning.reel.entity.Reel;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ReelRepository extends JpaRepository<Reel, Long> {

    @EntityGraph(attributePaths = {"author", "course"})
    Page<Reel> findAllByOrderByCreatedAtDesc(Pageable pageable);

    @EntityGraph(attributePaths = {"author", "course"})
    Page<Reel> findByCourseIdOrderByCreatedAtDesc(Long courseId, Pageable pageable);

    @EntityGraph(attributePaths = {"author", "course"})
    Page<Reel> findByAuthorIdOrderByCreatedAtDesc(Long authorId, Pageable pageable);

    @Modifying
    @Query("update Reel r set r.views = r.views + 1 where r.id = :id")
    int incrementViews(@Param("id") Long id);

    @Modifying
    @Query("update Reel r set r.likes = r.likes + :delta where r.id = :id")
    int addLikes(@Param("id") Long id, @Param("delta") long delta);
}
