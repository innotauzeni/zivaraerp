package com.elearning.flashcard;

import java.util.Collection;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface DeckRepository extends JpaRepository<Deck, Long> {
    @Query("select d from Deck d left join fetch d.course join fetch d.owner where d.owner.id = :ownerId and d.course is null order by d.updatedAt desc")
    List<Deck> personal(@Param("ownerId") Long ownerId);

    @Query("select d from Deck d join fetch d.course join fetch d.owner where d.course.id in :courseIds order by d.course.title, d.title")
    List<Deck> forCourses(@Param("courseIds") Collection<Long> courseIds);
}
