package com.elearning.mail;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;

public interface EmailLogRepository extends JpaRepository<EmailLog, Long> {
    @Query(value = """
            select e from EmailLog e
            where (:status is null or e.status = :status)
              and (:q is null or lower(e.toAddress) like :q or lower(e.subject) like :q or lower(e.originalTo) like :q)
            order by e.createdAt desc, e.id desc
            """,
            countQuery = """
            select count(e) from EmailLog e
            where (:status is null or e.status = :status)
              and (:q is null or lower(e.toAddress) like :q or lower(e.subject) like :q or lower(e.originalTo) like :q)
            """)
    Page<EmailLog> search(@Param("status") EmailLog.Status status, @Param("q") String q, Pageable pageable);

    @Modifying
    @Query("delete from EmailLog e where e.createdAt < :before")
    int purgeBefore(@Param("before") LocalDateTime before);
}
