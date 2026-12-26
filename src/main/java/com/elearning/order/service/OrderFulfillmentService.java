package com.elearning.order.service;

import com.elearning.cart.repository.CartItemRepository;
import com.elearning.enrollment.entity.Enrollment;
import com.elearning.enrollment.entity.EnrollmentSource;
import com.elearning.enrollment.repository.EnrollmentRepository;
import com.elearning.order.entity.CourseOrder;
import com.elearning.order.entity.OrderItem;
import com.elearning.order.entity.OrderStatus;
import com.elearning.order.repository.OrderRepository;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;

/** Applies a payment outcome to an order exactly once (row-locked, idempotent). */
@Service
@RequiredArgsConstructor
public class OrderFulfillmentService {
    private static final Logger log = LoggerFactory.getLogger(OrderFulfillmentService.class);

    private final com.elearning.integration.webhook.Webhooks webhooks;
    private final OrderRepository orderRepository;
    private final EnrollmentRepository enrollmentRepository;
    private final CartItemRepository cartRepository;
    private final com.elearning.enrollment.service.AccessGranter granter;
    private final com.elearning.coins.CoinLedger coinLedger;
    private final com.elearning.organization.service.OrgSeatService seatService;
    private final com.elearning.organization.service.OrgSubscriptionService subscriptionService;
    private final com.elearning.coupon.repository.CouponRepository couponRepository;
    private final com.elearning.earnings.service.EarningsService earningsService;
    private final com.elearning.notification.service.NotificationService notifications;

    /**
     * @param amountPaid amount reported by the provider; a PAID result with a different amount is rejected
     */
    @Transactional
    public void apply(Long orderId, OrderStatus outcome, String providerReference, BigDecimal amountPaid) {
        CourseOrder order = orderRepository.findByIdForUpdate(orderId).orElseThrow();
        if (order.getStatus() != OrderStatus.PENDING || outcome == OrderStatus.PENDING) {
            return; // already settled, or nothing new
        }
        if (providerReference != null) {
            order.setProviderReference(providerReference);
        }
        if (outcome == OrderStatus.PAID) {
            if (amountPaid != null && amountPaid.compareTo(order.getTotal()) != 0) {
                log.error("Order {} paid {} but total is {}; not fulfilling", order.getReference(),
                        amountPaid, order.getTotal());
                order.setStatus(OrderStatus.FAILED);
                order.setFailureReason("Amount mismatch: paid " + amountPaid);
                return;
            }
            markPaid(order);
            webhooks.publish(com.elearning.integration.webhook.WebhookEvent.OrderPaid, order.getReference(), order.getOrganization() == null ? null : order.getOrganization().getId(),
                    com.elearning.order.dto.OrderDtos.OrderResponse.from(order));
        } else {
            order.setStatus(outcome);
            if (order.getFailureReason() == null) {
                order.setFailureReason(outcome == OrderStatus.CANCELLED ? "Payment was cancelled" : "Payment failed");
            }
            webhooks.publish(com.elearning.integration.webhook.WebhookEvent.OrderFailed, order.getReference(), order.getOrganization() == null ? null : order.getOrganization().getId(),
                    com.elearning.order.dto.OrderDtos.OrderResponse.from(order));
        }
    }

    private void markPaid(CourseOrder order) {
        order.setStatus(OrderStatus.PAID);
        order.setPaidAt(LocalDateTime.now());
        order.setFailureReason(null);
        order.setRedirectUrl(null);
        notifications.notify(order.getUser(), com.elearning.notification.entity.NotificationType.ORDER, "Payment received: " + order.getReference(),
                "Total " + order.getTotal() + ". Thank you!",
                order.getOrganization() != null ? "/organizations/" + order.getOrganization().getId() : "/purchases");
        List<Long> courseIds = order.getItems().stream()
                .map(OrderItem::getCourse).filter(Objects::nonNull).map(c -> c.getId()).toList();
        switch (order.getKind()) {
            case SEATS -> order.getItems().forEach(i -> {
                if (i.getCourse() != null) seatService.addSeats(order.getOrganization(), i.getCourse(), i.getQuantity());
            });
            case SUBSCRIPTION -> subscriptionService.activate(order.getSubscription());
            case COINS -> coinLedger.creditPurchase(order);
            default -> {
                for (OrderItem item : order.getItems()) {
                    if (item.getCourse() == null) continue;
                    if (granter.grant(order.getUser(), item.getCourse(), EnrollmentSource.PURCHASE, item.getPrice(), null, null).isEmpty()) {
                        // paid twice for the same course (two pending orders); flag it for a manual refund
                        log.warn("Order {}: user already has course {}", order.getReference(), item.getCourse().getId());
                    }
                }
                if (!courseIds.isEmpty()) cartRepository.deleteByUserIdAndCourseIds(order.getUser().getId(), courseIds);
            }
        }
        if (order.getCouponCode() != null) {
            couponRepository.incrementRedemptions(order.getCouponCode());
        }
        earningsService.recordSale(order);
        log.info("Order {} ({}) paid", order.getReference(), order.getKind());
    }
}
