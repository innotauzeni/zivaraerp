package com.elearning.resource.repository;

import com.elearning.resource.entity.LessonResource;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;

public interface LessonResourceRepository extends JpaRepository<LessonResource, Long> {

    @Query("select r from LessonResource r where r.lesson.id in :lessonIds order by r.createdAt")
    List<LessonResource> findByLessonIds(@Param("lessonIds") Collection<Long> lessonIds);

    @Query("select r.fileKey from LessonResource r where r.lesson.section.id = :sectionId")
    List<String> fileKeysBySection(@Param("sectionId") Long sectionId);

    @Query("select r.fileKey from LessonResource r where r.lesson.id = :lessonId")
    List<String> fileKeysByLesson(@Param("lessonId") Long lessonId);

    @Query("select r.fileKey from LessonResource r where r.lesson.section.course.id = :courseId")
    List<String> fileKeysByCourse(@Param("courseId") Long courseId);
}
