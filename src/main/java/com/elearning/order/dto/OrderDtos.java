package com.elearning.order.dto;

import com.elearning.order.entity.CourseOrder;
import com.elearning.order.entity.OrderStatus;
import com.elearning.payment.PaymentMethod;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public final class OrderDtos {
    private OrderDtos() {
    }

    /**
     * @param courseIds "Buy now" for these courses; leave empty to check out the whole cart.
     * @param phone     Required for ECOCASH / ONEMONEY / INNBUCKS, e.g. 0771234567.
     */
    public record CheckoutRequest(
            @NotNull PaymentMethod method,
            @Pattern(regexp = "07\\d{8}", message = "Use a Zimbabwean mobile number like 0771234567")
            String phone,
            List<Long> courseIds,
            String couponCode,
            /** Required when method = GATEWAY. */
            Long gatewayId
    ) {
    }

    public record OrderItemResponse(Long courseId, String title, int quantity, BigDecimal listPrice, BigDecimal discount,
                                    BigDecimal price) {
    }

    /**
     * For WEB payments send the buyer to {@code redirectUrl}; for mobile payments show {@code instructions}
     * and poll GET /orders/{reference} until the status is no longer PENDING.
     */
    public record OrderResponse(
            String reference, com.elearning.order.entity.OrderKind kind, Long organizationId, String organizationName,
            OrderStatus status, PaymentMethod method, String gatewayName, String currency,
            BigDecimal subtotal, BigDecimal discountTotal, String couponCode, BigDecimal total,
            List<OrderItemResponse> items, String redirectUrl, String instructions, String failureReason,
            String providerReference, String buyerEmail,
            LocalDateTime createdAt, LocalDateTime paidAt, LocalDateTime refundedAt
    ) {
        public static OrderResponse from(CourseOrder o) {
            return new OrderResponse(o.getReference(), o.getKind(),
                    o.getOrganization() == null ? null : o.getOrganization().getId(),
                    o.getOrganization() == null ? null : o.getOrganization().getName(),
                    o.getStatus(), o.getMethod(), o.getGateway() == null ? null : o.getGateway().getName(), o.getCurrency(),
                    o.getSubtotal(), o.getDiscountTotal(), o.getCouponCode(), o.getTotal(),
                    o.getItems().stream()
                            .map(i -> new OrderItemResponse(i.getCourse() == null ? null : i.getCourse().getId(),
                                    i.getCourseTitle(), i.getQuantity(), i.getListPrice(), i.getDiscount(), i.getPrice()))
                            .toList(),
                    o.getStatus() == OrderStatus.PENDING ? o.getRedirectUrl() : null,
                    o.getInstructions(), o.getFailureReason(), o.getProviderReference(), o.getUser().getEmail(),
                    o.getCreatedAt(), o.getPaidAt(), o.getRefundedAt());
        }
    }
}
