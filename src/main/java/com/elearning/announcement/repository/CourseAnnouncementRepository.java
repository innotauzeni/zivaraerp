package com.elearning.announcement.repository;

import com.elearning.announcement.entity.CourseAnnouncement;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CourseAnnouncementRepository extends JpaRepository<CourseAnnouncement, Long> {
    @EntityGraph(attributePaths = "author")
    Page<CourseAnnouncement> findByCourseIdOrderByCreatedAtDescIdDesc(Long courseId, Pageable pageable);
}
