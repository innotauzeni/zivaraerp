package com.elearning.scorm;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

public interface ScormRegistrationRepository extends JpaRepository<ScormRegistration, Long> {
    Optional<ScormRegistration> findByLessonIdAndUserId(Long lessonId, Long userId);
}
