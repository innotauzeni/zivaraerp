package com.elearning.organization.repository;

import com.elearning.organization.entity.OrgSubscription;
import com.elearning.organization.entity.SubscriptionStatus;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;

public interface OrgSubscriptionRepository extends JpaRepository<OrgSubscription, Long> {

    @EntityGraph(attributePaths = "category")
    List<OrgSubscription> findByOrganizationIdOrderByCreatedAtDesc(Long organizationId);

    /** Active subscriptions of organisations where the user is an ACTIVE member. */
    @Query("""
            select s from OrgSubscription s join fetch s.organization o left join fetch s.category
            where s.status = com.elearning.organization.entity.SubscriptionStatus.ACTIVE
              and s.startsAt <= :now and s.endsAt > :now
              and exists (select m from OrgMember m where m.organization = o and m.user.id = :userId
                          and m.status = com.elearning.organization.entity.MemberStatus.ACTIVE)
            """)
    List<OrgSubscription> findActiveForUser(@Param("userId") Long userId, @Param("now") LocalDateTime now);

    /** Latest end date of the organisation's active subscriptions (renewals start from here). */
    @Query("select max(s.endsAt) from OrgSubscription s where s.organization.id = :orgId and s.status = :status")
    LocalDateTime latestEnd(@Param("orgId") Long orgId, @Param("status") SubscriptionStatus status);

    @EntityGraph(attributePaths = {"organization", "category"})
    List<OrgSubscription> findByStatusOrderByEndsAtDesc(SubscriptionStatus status);
}
