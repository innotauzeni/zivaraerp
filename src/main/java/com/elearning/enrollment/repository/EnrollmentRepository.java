package com.elearning.enrollment.repository;

import com.elearning.enrollment.entity.Enrollment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface EnrollmentRepository extends JpaRepository<Enrollment, Long> {

    /** Raw lookup, whatever the access state (use findActive... for access checks). */
    Optional<Enrollment> findByUserEmailAndCourseId(String email, Long courseId);

    Optional<Enrollment> findByUserIdAndCourseId(Long userId, Long courseId);

    /** An enrollment that currently gives access: subscription enrollments only while the subscription runs. */
    @Query("""
            select e from Enrollment e left join e.subscription s
            where e.user.email = :email and e.course.id = :courseId
              and (s is null or (s.status = com.elearning.organization.entity.SubscriptionStatus.ACTIVE
                                 and s.startsAt <= :now and s.endsAt > :now))
            """)
    Optional<Enrollment> findActive(@Param("email") String email, @Param("courseId") Long courseId,
                                    @Param("now") java.time.LocalDateTime now);

    default Optional<Enrollment> findActiveByUserEmailAndCourseId(String email, Long courseId) {
        return findActive(email, courseId, java.time.LocalDateTime.now());
    }

    @Query("""
            select count(e) > 0 from Enrollment e left join e.subscription s
            where e.user.id = :userId and e.course.id = :courseId
              and (s is null or (s.status = com.elearning.organization.entity.SubscriptionStatus.ACTIVE
                                 and s.startsAt <= :now and s.endsAt > :now))
            """)
    boolean hasActive(@Param("userId") Long userId, @Param("courseId") Long courseId,
                      @Param("now") java.time.LocalDateTime now);

    default boolean hasActiveAccess(Long userId, Long courseId) {
        return hasActive(userId, courseId, java.time.LocalDateTime.now());
    }

    /** Distinct members using a subscription (counts against its seats). */
    @Query("select count(distinct e.user.id) from Enrollment e where e.subscription.id = :subscriptionId")
    long countSubscriptionUsers(@Param("subscriptionId") Long subscriptionId);

    @Query("select count(e) > 0 from Enrollment e where e.subscription.id = :subscriptionId and e.user.id = :userId")
    boolean usesSubscription(@Param("subscriptionId") Long subscriptionId, @Param("userId") Long userId);

    /** Learning progress of an organisation's people (seat and subscription enrollments). */
    String ORG_PROGRESS_WHERE = """
             where e.organization.id = :orgId
               and (:q is null or lower(u.fullName) like :q or lower(u.email) like :q or lower(c.title) like :q)
               and (:courseId is null or c.id = :courseId)
               and (:completed is null or (:completed = true and e.completedAt is not null)
                                       or (:completed = false and e.completedAt is null))
            """;

    @Query(value = "select e from Enrollment e join fetch e.user u join fetch e.course c" + ORG_PROGRESS_WHERE
            + " order by u.fullName, e.createdAt",
            countQuery = "select count(e) from Enrollment e join e.user u join e.course c" + ORG_PROGRESS_WHERE)
    org.springframework.data.domain.Page<Enrollment> pageByOrganization(@Param("orgId") Long orgId, @Param("q") String q,
                                                                         @Param("courseId") Long courseId,
                                                                         @Param("completed") Boolean completed,
                                                                         org.springframework.data.domain.Pageable pageable);

    /** Rows of [total, completed] enrollments of an organisation. */
    @Query("select count(e), sum(case when e.completedAt is not null then 1 else 0 end) from Enrollment e where e.organization.id = :orgId")
    List<Object[]> organizationTotals(@Param("orgId") Long orgId);

    /** Rows of [instructorId, completedSeconds] by members of a subscription. */
    @Query("""
            select e.course.instructor.id, coalesce(sum(p.lesson.durationSeconds), 0)
            from LessonProgress p join p.enrollment e
            where e.subscription.id = :subscriptionId and p.completed = true
            group by e.course.instructor.id
            """)
    List<Object[]> completedSecondsByInstructor(@Param("subscriptionId") Long subscriptionId);

    /** Rows of [instructorId, enrollmentCount] in a subscription (fallback weighting). */
    @Query("select e.course.instructor.id, count(e) from Enrollment e where e.subscription.id = :subscriptionId group by e.course.instructor.id")
    List<Object[]> enrollmentsByInstructor(@Param("subscriptionId") Long subscriptionId);

    @Modifying
    @Query("delete from Enrollment e where e.organization.id = :orgId and e.user.id = :userId")
    int deleteOrganizationEnrollments(@Param("orgId") Long orgId, @Param("userId") Long userId);

    boolean existsByUserIdAndCourseId(Long userId, Long courseId);

    boolean existsByCourseId(Long courseId);

    long countByCourseId(Long courseId);

    /** Rows of [courseId, students]. */
    @Query("select e.course.id, count(e) from Enrollment e where e.course.id in :ids group by e.course.id")
    List<Object[]> countByCourseIds(@Param("ids") java.util.Collection<Long> courseIds);

    /** Most-enrolled published course ids, most popular first. */
    @Query("""
            select e.course.id from Enrollment e
            where e.course.status = com.elearning.course.entity.CourseStatus.PUBLISHED
            group by e.course.id order by count(e) desc
            """)
    List<Long> popularCourseIds(org.springframework.data.domain.Pageable pageable);

    @Query("select count(distinct e.user.id) from Enrollment e")
    long countDistinctLearners();

    long countByCourseInstructorId(Long instructorId);

    long countByCourseInstructorIdAndCreatedAtAfter(Long instructorId, java.time.LocalDateTime since);

    /** Rows of [courseId, studentCount] for one instructor's courses. */
    @Query("select e.course.id, count(e) from Enrollment e where e.course.instructor.id = :instructorId group by e.course.id")
    List<Object[]> countPerCourseForInstructor(@Param("instructorId") Long instructorId);

    @Query("""
            select e from Enrollment e
            join fetch e.user
            join fetch e.course c
            where c.instructor.id = :instructorId
            order by e.createdAt desc
            """)
    List<Enrollment> recentForInstructor(@Param("instructorId") Long instructorId,
                                         org.springframework.data.domain.Pageable pageable);

    @Query("""
            select e from Enrollment e
            join fetch e.course c
            join fetch c.instructor
            left join e.subscription s
            where e.user.email = :email
              and (s is null or (s.status = com.elearning.organization.entity.SubscriptionStatus.ACTIVE
                                 and s.startsAt <= CURRENT_TIMESTAMP and s.endsAt > CURRENT_TIMESTAMP))
            order by coalesce(e.lastAccessedAt, e.createdAt) desc
            """)
    List<Enrollment> findMyLearning(@Param("email") String email);

    String COURSE_STUDENTS_WHERE = """
             where e.course.id = :courseId
               and (:q is null or lower(u.fullName) like :q or lower(u.email) like :q)
            """;

    @Query(value = "select e from Enrollment e join fetch e.user u" + COURSE_STUDENTS_WHERE + " order by e.createdAt desc, e.id desc",
            countQuery = "select count(e) from Enrollment e join e.user u" + COURSE_STUDENTS_WHERE)
    org.springframework.data.domain.Page<Enrollment> pageByCourse(@Param("courseId") Long courseId, @Param("q") String q,
                                                                   org.springframework.data.domain.Pageable pageable);

    /** Ids of users who currently have access to the course (ended subscriptions excluded). */
    @Query("""
            select distinct e.user.id from Enrollment e left join e.subscription s
            where e.course.id = :courseId
              and (s is null or (s.status = com.elearning.organization.entity.SubscriptionStatus.ACTIVE
                                 and s.startsAt <= :now and s.endsAt > :now))
            """)
    List<Long> activeUserIds(@Param("courseId") Long courseId, @Param("now") java.time.LocalDateTime now);
}
