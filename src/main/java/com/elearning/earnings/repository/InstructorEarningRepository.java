package com.elearning.earnings.repository;

import com.elearning.earnings.entity.EarningStatus;
import com.elearning.earnings.entity.EarningType;
import com.elearning.earnings.entity.InstructorEarning;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface InstructorEarningRepository extends JpaRepository<InstructorEarning, Long> {

    Optional<InstructorEarning> findByOrderItemIdAndType(Long orderItemId, EarningType type);

    Page<InstructorEarning> findByInstructorIdOrderByCreatedAtDesc(Long instructorId, Pageable pageable);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select e from InstructorEarning e where e.instructor.id = :instructorId and e.status = :status")
    List<InstructorEarning> lockByInstructorAndStatus(@Param("instructorId") Long instructorId,
                                                      @Param("status") EarningStatus status);

    @Query("""
            select coalesce(sum(e.net), 0) from InstructorEarning e
            where e.instructor.id = :instructorId and e.status = :status
            """)
    BigDecimal sumNetByStatus(@Param("instructorId") Long instructorId, @Param("status") EarningStatus status);

    /** Net of everything not reversed (refund adjustments are negative). */
    @Query("""
            select coalesce(sum(e.net), 0) from InstructorEarning e
            where e.instructor.id = :instructorId and e.status <> com.elearning.earnings.entity.EarningStatus.REVERSED
            """)
    BigDecimal sumLifetimeNet(@Param("instructorId") Long instructorId);

    @Query("""
            select count(e) from InstructorEarning e
            where e.instructor.id = :instructorId and e.type = com.elearning.earnings.entity.EarningType.SALE
              and e.status <> com.elearning.earnings.entity.EarningStatus.REVERSED
            """)
    long countSales(@Param("instructorId") Long instructorId);

    /** Rows of [courseId, courseTitle, sales, net] for one instructor, best first. */
    @Query("""
            select e.course.id, e.courseTitle,
                   sum(case when e.type = com.elearning.earnings.entity.EarningType.SALE then 1 else 0 end),
                   sum(e.net)
            from InstructorEarning e
            where e.instructor.id = :instructorId and e.status <> com.elearning.earnings.entity.EarningStatus.REVERSED
            group by e.course.id, e.courseTitle
            order by sum(e.net) desc
            """)
    List<Object[]> byCourse(@Param("instructorId") Long instructorId);

    /** Rows of [instructorId, fullName, email, available, lifetimeNet] for every instructor with earnings. */
    @Query("""
            select e.instructor.id, e.instructor.fullName, e.instructor.email,
                   sum(case when e.status = com.elearning.earnings.entity.EarningStatus.AVAILABLE then e.net else 0 end),
                   sum(case when e.status <> com.elearning.earnings.entity.EarningStatus.REVERSED then e.net else 0 end)
            from InstructorEarning e
            group by e.instructor.id, e.instructor.fullName, e.instructor.email
            order by e.instructor.fullName
            """)
    List<Object[]> balancesByInstructor();

    /** [gross, platformFee, net] over all non-reversed rows. */
    @Query("""
            select coalesce(sum(e.gross), 0), coalesce(sum(e.platformFee), 0), coalesce(sum(e.net), 0)
            from InstructorEarning e where e.status <> com.elearning.earnings.entity.EarningStatus.REVERSED
            """)
    List<Object[]> platformTotals();

    /** Rows of [courseId, courseTitle, instructorName, sales, gross] best-selling first. */
    @Query("""
            select e.course.id, e.courseTitle, e.instructor.fullName,
                   sum(case when e.type = com.elearning.earnings.entity.EarningType.SALE then 1 else 0 end),
                   sum(e.gross)
            from InstructorEarning e
            where e.status <> com.elearning.earnings.entity.EarningStatus.REVERSED
            group by e.course.id, e.courseTitle, e.instructor.fullName
            having sum(e.gross) > 0
            order by sum(e.gross) desc
            """)
    List<Object[]> topCourses(Pageable pageable);

    /** Rows of [yyyy-MM, gross, platformFee, net]; instructorId null = whole platform. */
    @Query(value = """
            select date_format(created_at, '%Y-%m') as month, sum(gross), sum(platform_fee), sum(net)
            from instructor_earnings
            where created_at >= :from and status <> 'REVERSED'
              and (:instructorId is null or instructor_id = :instructorId)
            group by date_format(created_at, '%Y-%m')
            """, nativeQuery = true)
    List<Object[]> monthly(@Param("from") LocalDateTime from, @Param("instructorId") Long instructorId);
}
