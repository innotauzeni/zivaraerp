package com.elearning.planning;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SchemeRepository extends JpaRepository<SchemeOfWork, Long> {
    @Query("select s from SchemeOfWork s where s.teacher.id = :teacherId order by s.year desc, s.term desc, s.subject")
    List<SchemeOfWork> mine(@Param("teacherId") Long teacherId);

    @Query("select s from SchemeOfWork s join fetch s.teacher order by s.year desc, s.term desc, s.updatedAt desc")
    List<SchemeOfWork> all();
}
