package com.elearning.reel.repository;

import com.elearning.reel.entity.ReelLike;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;

public interface ReelLikeRepository extends JpaRepository<ReelLike, ReelLike.Key> {
    @Query("select l.id.reelId from ReelLike l where l.id.userId = :userId and l.id.reelId in :reelIds")
    List<Long> likedAmong(@Param("userId") Long userId, @Param("reelIds") Collection<Long> reelIds);
}
