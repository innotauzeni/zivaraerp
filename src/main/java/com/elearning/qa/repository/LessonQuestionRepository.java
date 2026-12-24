package com.elearning.qa.repository;

import com.elearning.qa.entity.LessonQuestion;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface LessonQuestionRepository extends JpaRepository<LessonQuestion, Long> {
    String COURSE_WHERE = """
             where q.course.id = :courseId
               and (:lessonId is null or l.id = :lessonId)
               and (:q is null or lower(q.title) like :q or lower(q.body) like :q)
               and (:unanswered = false or q.answerCount = 0)
               and (:userId is null or u.id = :userId)
            """;

    @Query(value = "select q from LessonQuestion q join fetch q.user u left join fetch q.lesson l" + COURSE_WHERE
            + " order by q.createdAt desc, q.id desc",
            countQuery = "select count(q) from LessonQuestion q join q.user u left join q.lesson l" + COURSE_WHERE)
    Page<LessonQuestion> search(@Param("courseId") Long courseId, @Param("lessonId") Long lessonId, @Param("q") String q,
                                @Param("unanswered") boolean unanswered, @Param("userId") Long userId, Pageable pageable);

    String INBOX_WHERE = """
             where (:instructorId is null or c.instructor.id = :instructorId)
               and (:courseId is null or c.id = :courseId)
               and (:unanswered = false or q.instructorAnswered = false)
               and (:q is null or lower(q.title) like :q or lower(q.body) like :q)
            """;

    /** Questions across an instructor's courses (instructorId null = every course, for admins). */
    @Query(value = "select q from LessonQuestion q join fetch q.user u join fetch q.course c left join fetch q.lesson l" + INBOX_WHERE
            + " order by q.instructorAnswered asc, q.createdAt desc, q.id desc",
            countQuery = "select count(q) from LessonQuestion q join q.course c" + INBOX_WHERE)
    Page<LessonQuestion> inbox(@Param("instructorId") Long instructorId, @Param("courseId") Long courseId,
                               @Param("unanswered") boolean unanswered, @Param("q") String q, Pageable pageable);

    @Query("""
            select count(q) from LessonQuestion q
            where (:instructorId is null or q.course.instructor.id = :instructorId) and q.instructorAnswered = false
            """)
    long countAwaitingInstructor(@Param("instructorId") Long instructorId);
}
