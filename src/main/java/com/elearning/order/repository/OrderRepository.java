package com.elearning.order.repository;

import com.elearning.order.entity.CourseOrder;
import com.elearning.order.entity.OrderStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface OrderRepository extends JpaRepository<CourseOrder, Long> {

    @Query("""
            select distinct o from CourseOrder o
            join fetch o.user
            left join fetch o.items
            where o.reference = :reference
            """)
    Optional<CourseOrder> findDetailedByReference(@Param("reference") String reference);

    /** Row lock so a Paynow callback and a client poll can't fulfil the same order twice. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from CourseOrder o where o.id = :id")
    Optional<CourseOrder> findByIdForUpdate(@Param("id") Long id);

    @Query("""
            select distinct o from CourseOrder o
            join fetch o.user
            left join fetch o.items
            where o.user.email = :email
            order by o.createdAt desc
            """)
    List<CourseOrder> findMine(@Param("email") String email);

    @EntityGraph(attributePaths = "user")
    Page<CourseOrder> findAllByOrderByCreatedAtDesc(Pageable pageable);

    @EntityGraph(attributePaths = "user")
    Page<CourseOrder> findByStatusOrderByCreatedAtDesc(OrderStatus status, Pageable pageable);

    boolean existsByReference(String reference);

    long countByStatus(OrderStatus status);

    @org.springframework.data.jpa.repository.EntityGraph(attributePaths = "items")
    Optional<CourseOrder> findFirstBySubscriptionIdAndStatus(Long subscriptionId, OrderStatus status);

    @Query("""
            select distinct o from CourseOrder o
            join fetch o.user
            left join fetch o.items
            where o.organization.id = :orgId
            order by o.createdAt desc
            """)
    List<CourseOrder> findByOrganization(@Param("orgId") Long orgId);

    @org.springframework.data.jpa.repository.Query("select o from CourseOrder o where o.gateway.id = :gatewayId and o.providerReference = :ref")
    java.util.Optional<CourseOrder> findByGatewayIdAndProviderReference(@org.springframework.data.repository.query.Param("gatewayId") Long gatewayId,
                                                                        @org.springframework.data.repository.query.Param("ref") String providerReference);
}
