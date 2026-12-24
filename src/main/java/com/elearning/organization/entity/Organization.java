package com.elearning.organization.entity;

import com.elearning.common.entity.BaseEntity;
import com.elearning.user.entity.User;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** A company or institution that buys course seats or a catalog subscription for its people. */
@Entity
@Getter
@Setter
@NoArgsConstructor
@Table(name = "organizations", uniqueConstraints = {
        @UniqueConstraint(name = "uk_organizations_slug", columnNames = "slug")})
public class Organization extends BaseEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 150)
    private String name;

    @Column(nullable = false, length = 170)
    private String slug;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private OrgType type;

    /** Billing contact (shown on invoices). */
    @Column(name = "contact_email", nullable = false, length = 150)
    private String contactEmail;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "created_by", nullable = false)
    private User createdBy;
}
