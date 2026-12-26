package com.elearning.user.repository;

import com.elearning.user.entity.User;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface UserRepository extends JpaRepository<User, Long> {
    Optional<User> findByEmail(String email);

    /** Loads the user with roles and their permissions in one query (used for authentication). */
    @EntityGraph(attributePaths = {"roles", "roles.permissions"})
    @Query("select u from User u where u.email = :email")
    Optional<User> findWithAuthoritiesByEmail(@Param("email") String email);

    @EntityGraph(attributePaths = {"roles", "roles.permissions"})
    @Query("select u from User u where u.id = :id")
    Optional<User> findWithAuthoritiesById(@Param("id") Long id);

    String SEARCH_WHERE = """
             where (:q is null or lower(u.fullName) like :q or lower(u.email) like :q)
               and (:status is null or u.status = :status)
               and (:role is null or u.id in (select u2.id from User u2 join u2.roles r where r.name = :role))
            """;

    /** One page of matching user ids (roles are loaded separately, so the page is computed in SQL). */
    @Query(value = "select u.id from User u" + SEARCH_WHERE + " order by u.fullName, u.id",
            countQuery = "select count(u) from User u" + SEARCH_WHERE)
    org.springframework.data.domain.Page<Long> searchIds(@Param("q") String q,
                                                         @Param("status") com.elearning.user.entity.AccountStatus status,
                                                         @Param("role") String role,
                                                         org.springframework.data.domain.Pageable pageable);

    @EntityGraph(attributePaths = "roles")
    @Query("select u from User u where u.id in :ids")
    List<User> findWithRolesByIdIn(@Param("ids") java.util.Collection<Long> ids);

    boolean existsByRolesId(Long roleId);

    /** Rows of [roleName, userCount]. */
    @Query("select r.name, count(distinct u) from User u join u.roles r group by r.name")
    List<Object[]> countByRole();

    long countByCreatedAtAfter(java.time.LocalDateTime since);

    @org.springframework.data.jpa.repository.Query("select count(distinct u) from User u join u.roles r where r.name = :role and u.status = com.elearning.user.entity.AccountStatus.ACTIVE")
    long countByRoleName(@org.springframework.data.repository.query.Param("role") String role);
}
