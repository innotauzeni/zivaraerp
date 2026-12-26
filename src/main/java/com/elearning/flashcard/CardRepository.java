package com.elearning.flashcard;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CardRepository extends JpaRepository<Card, Long> {
    @Query("select c from Card c where c.deck.id = :deckId order by c.sortOrder, c.id")
    List<Card> forDeck(@Param("deckId") Long deckId);

    long countByDeckId(Long deckId);
}
