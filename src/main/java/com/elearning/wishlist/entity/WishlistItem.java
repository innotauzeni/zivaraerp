package com.elearning.wishlist.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.io.Serializable;
import java.time.LocalDateTime;

/** A course a user saved for later. */
@Entity
@Getter
@Setter
@NoArgsConstructor
@IdClass(WishlistItem.Key.class)
@Table(name = "wishlist_items")
public class WishlistItem {
    @Id
    @Column(name = "user_id")
    private Long userId;

    @Id
    @Column(name = "course_id")
    private Long courseId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    public WishlistItem(Long userId, Long courseId) {
        this.userId = userId;
        this.courseId = courseId;
    }

    @PrePersist
    void onCreate() {
        if (createdAt == null) createdAt = LocalDateTime.now();
    }

    @Getter
    @Setter
    @NoArgsConstructor
    @lombok.AllArgsConstructor
    @lombok.EqualsAndHashCode
    public static class Key implements Serializable {
        private Long userId;
        private Long courseId;
    }
}
