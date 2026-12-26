package com.elearning.flashcard;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

public interface ReviewRepository extends JpaRepository<Review, Long> {
    Optional<Review> findByUserIdAndCardId(Long userId, Long cardId);

    List<Review> findByUserIdAndCardIdIn(Long userId, Collection<Long> cardIds);
}
