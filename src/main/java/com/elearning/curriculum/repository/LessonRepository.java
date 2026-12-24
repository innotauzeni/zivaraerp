package com.elearning.curriculum.repository;

import com.elearning.curriculum.entity.Lesson;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface LessonRepository extends JpaRepository<Lesson, Long> {

    @Query("""
            select l from Lesson l join fetch l.section s
            where s.course.id = :courseId
            order by s.sortOrder, l.sortOrder
            """)
    List<Lesson> findByCourseId(@Param("courseId") Long courseId);

    List<Lesson> findBySectionIdOrderBySortOrderAsc(Long sectionId);

    @Query("select coalesce(max(l.sortOrder), 0) from Lesson l where l.section.id = :sectionId")
    int maxSortOrder(@Param("sectionId") Long sectionId);

    long countBySectionCourseId(Long courseId);

    /** Rows of [courseId, lessonCount]. */
    @Query("""
            select s.course.id, count(l) from Lesson l join l.section s
            where s.course.id in :courseIds
            group by s.course.id
            """)
    List<Object[]> countByCourseIds(@Param("courseIds") java.util.Collection<Long> courseIds);

    @Query("select l.videoKey from Lesson l where l.section.course.id = :courseId and l.videoKey is not null")
    List<String> findVideoKeysByCourseId(@Param("courseId") Long courseId);

    @Query("select l.videoKey from Lesson l where l.section.id = :sectionId and l.videoKey is not null")
    List<String> findVideoKeysBySectionId(@Param("sectionId") Long sectionId);
}
