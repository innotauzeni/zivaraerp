package com.elearning.user.service;

import com.elearning.common.exception.ResourceNotFoundException;
import com.elearning.common.util.TransactionUtils;
import com.elearning.integration.webhook.WebhookDocuments;
import com.elearning.integration.webhook.WebhookEvent;
import com.elearning.integration.webhook.Webhooks;
import com.elearning.rbac.entity.RoleNames;
import com.elearning.storage.StorageService;
import com.elearning.user.entity.User;
import com.elearning.user.repository.UserRepository;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Permanently deletes a user who has no teaching or financial history. Their learning data (enrollments,
 * progress, attempts, certificates, reviews, Q&A, notifications, sessions…) is removed by ON DELETE CASCADE.
 * Users who teach or have money records must be disabled instead, so reports and payouts stay correct.
 */
@Service
@RequiredArgsConstructor
public class UserDeletionService {
    private final UserRepository userRepository;
    private final EntityManager em;
    private final StorageService storageService;
    private final Webhooks webhooks;

    /** What would block deletion: label → count (empty = can be deleted). */
    public record DeletionCheck(boolean deletable, Map<String, Long> blockers, String message) {
    }

    private static final Map<String, String> BLOCKERS = new LinkedHashMap<>();

    static {
        BLOCKERS.put("courses they teach", "select count(*) from courses where instructor_id = ?1");
        BLOCKERS.put("orders", "select count(*) from orders where user_id = ?1");
        BLOCKERS.put("course sales", "select count(*) from order_items where instructor_id = ?1");
        BLOCKERS.put("earnings", "select count(*) from instructor_earnings where instructor_id = ?1");
        BLOCKERS.put("payouts", "select count(*) from payouts where instructor_id = ?1 or created_by = ?1");
        BLOCKERS.put("coupons they created", "select count(*) from coupons where created_by = ?1");
        BLOCKERS.put("organisations they created", "select count(*) from organizations where created_by = ?1");
    }

    @Transactional(readOnly = true)
    public DeletionCheck check(Long userId) {
        User user = find(userId);
        Map<String, Long> found = new LinkedHashMap<>();
        BLOCKERS.forEach((label, sql) -> {
            long n = ((Number) em.createNativeQuery(sql).setParameter(1, userId).getSingleResult()).longValue();
            if (n > 0) found.put(label, n);
        });
        String message = found.isEmpty() ? null : user.getFullName() + " has " + describe(found)
                + ". Disable the account instead so these records stay intact.";
        return new DeletionCheck(found.isEmpty(), found, message);
    }

    @Transactional
    public void delete(Long userId, String currentEmail) {
        User user = find(userId);
        if (user.getEmail().equalsIgnoreCase(currentEmail)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "You cannot delete your own account");
        }
        if (user.hasRole(RoleNames.SYSTEM_OWNER)) com.elearning.owner.OwnerGuard.requireOwner("Only a system owner can delete a system owner");
        if (user.hasRole(RoleNames.ADMIN) && countAdmins() <= 1) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "You cannot delete the last administrator");
        }
        DeletionCheck c = check(userId);
        if (!c.deletable()) throw new ResponseStatusException(HttpStatus.CONFLICT, c.message());

        String avatar = user.getAvatarKey();
        webhooks.publish(WebhookEvent.UserDeleted, user.getId(), null,
                WebhookDocuments.deleted(user.getId(), user.getFullName() + " <" + user.getEmail() + ">"));
        userRepository.delete(user);
        userRepository.flush();
        TransactionUtils.afterCommit(() -> storageService.delete(avatar));
    }

    private long countAdmins() {
        return ((Number) em.createNativeQuery("""
                select count(distinct ur.user_id) from user_roles ur join roles r on r.id = ur.role_id where r.name = ?1
                """).setParameter(1, RoleNames.ADMIN).getSingleResult()).longValue();
    }

    private static String describe(Map<String, Long> found) {
        List<String> parts = new ArrayList<>();
        found.forEach((label, n) -> parts.add(n + " " + label));
        return String.join(", ", parts);
    }

    private User find(Long id) {
        return userRepository.findById(id).orElseThrow(() -> new ResourceNotFoundException("User not found"));
    }
}
