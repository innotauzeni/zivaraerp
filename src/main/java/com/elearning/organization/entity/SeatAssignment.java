package com.elearning.organization.entity;

import com.elearning.common.entity.BaseEntity;
import com.elearning.user.entity.User;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** One used seat: a member who was given the course. Deleting it frees the seat and removes access. */
@Entity
@Getter
@Setter
@NoArgsConstructor
@Table(name = "seat_assignments", uniqueConstraints = {
        @UniqueConstraint(name = "uk_seat_assignments", columnNames = {"license_id", "user_id"})})
public class SeatAssignment extends BaseEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "license_id", nullable = false)
    private SeatLicense license;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;
}
