package com.elearning.mail;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/** One outgoing email and what happened to it. */
@Entity
@Getter
@Setter
@NoArgsConstructor
@Table(name = "email_log")
public class EmailLog {
    public enum Status { SENT, FAILED, SKIPPED }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "to_address", nullable = false, length = 200)
    private String toAddress;

    @Column(name = "original_to", length = 200)
    private String originalTo;

    @Column(nullable = false, length = 300)
    private String subject;

    @Column(nullable = false, length = 40)
    private String template;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Status status;

    @Column(length = 1000)
    private String error;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @PrePersist
    void onCreate() {
        if (createdAt == null) createdAt = LocalDateTime.now();
    }
}
