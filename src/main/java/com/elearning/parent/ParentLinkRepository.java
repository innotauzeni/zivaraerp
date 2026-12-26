package com.elearning.parent;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ParentLinkRepository extends JpaRepository<ParentLink, Long> {
    @Query("select l from ParentLink l join fetch l.student s where l.parent.id = :parentId order by s.fullName")
    List<ParentLink> childrenOf(@Param("parentId") Long parentId);

    @Query("select l from ParentLink l join fetch l.parent where l.student.id = :studentId order by l.createdAt")
    List<ParentLink> parentsOf(@Param("studentId") Long studentId);

    @Query("select l.parent.id from ParentLink l where l.student.id = :studentId")
    List<Long> parentIds(@Param("studentId") Long studentId);

    boolean existsByParentIdAndStudentId(Long parentId, Long studentId);

    Optional<ParentLink> findByParentIdAndStudentId(Long parentId, Long studentId);

    long countByParentId(Long parentId);
}
