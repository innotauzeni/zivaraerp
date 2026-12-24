package com.elearning.reel.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.io.Serializable;
import java.time.LocalDateTime;

@Entity
@Getter
@Setter
@NoArgsConstructor
@Table(name = "reel_likes")
public class ReelLike {
    @EmbeddedId
    private Key id;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    public ReelLike(Long reelId, Long userId) {
        this.id = new Key(reelId, userId);
    }

    @Embeddable
    public record Key(@Column(name = "reel_id") Long reelId, @Column(name = "user_id") Long userId) implements Serializable {
    }
}
