package com.elearning.scorm;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

public interface ScormPackageRepository extends JpaRepository<ScormPackage, Long> {
    Optional<ScormPackage> findByLessonId(Long lessonId);
}
