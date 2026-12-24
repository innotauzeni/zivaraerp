package com.elearning.organization.entity;

import com.elearning.common.entity.BaseEntity;
import com.elearning.course.entity.Course;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Seats an organisation owns for one course; every paid seat order adds to seatsTotal. */
@Entity
@Getter
@Setter
@NoArgsConstructor
@Table(name = "seat_licenses", uniqueConstraints = {
        @UniqueConstraint(name = "uk_seat_licenses_org_course", columnNames = {"organization_id", "course_id"})})
public class SeatLicense extends BaseEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "organization_id", nullable = false)
    private Organization organization;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "course_id", nullable = false)
    private Course course;

    @Column(name = "seats_total", nullable = false)
    private int seatsTotal;
}
