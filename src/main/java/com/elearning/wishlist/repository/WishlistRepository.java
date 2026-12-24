package com.elearning.wishlist.repository;

import com.elearning.course.entity.Course;
import com.elearning.wishlist.entity.WishlistItem;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface WishlistRepository extends JpaRepository<WishlistItem, WishlistItem.Key> {
    /** Saved courses that are still published, newest first. */
    @Query(value = """
            select c from WishlistItem w, Course c
            where w.userId = :userId and c.id = w.courseId
              and c.status = com.elearning.course.entity.CourseStatus.PUBLISHED
            order by w.createdAt desc
            """,
            countQuery = """
            select count(w) from WishlistItem w, Course c
            where w.userId = :userId and c.id = w.courseId
              and c.status = com.elearning.course.entity.CourseStatus.PUBLISHED
            """)
    Page<Course> findCourses(@Param("userId") Long userId, Pageable pageable);

    @Query("select w.courseId from WishlistItem w where w.userId = :userId")
    List<Long> courseIds(@Param("userId") Long userId);

    @Modifying
    @Query("delete from WishlistItem w where w.userId = :userId and w.courseId = :courseId")
    int remove(@Param("userId") Long userId, @Param("courseId") Long courseId);
}
