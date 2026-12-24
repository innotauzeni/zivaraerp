package com.elearning.cart.dto;

import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.util.List;

public final class CartDtos {
    private CartDtos() {
    }

    public record AddToCartRequest(@NotNull Long courseId) {
    }

    public record CartItemResponse(Long courseId, String title, String slug, String thumbnailUrl,
                                   String instructorName, BigDecimal listPrice, BigDecimal discount,
                                   BigDecimal price) {
    }

    /** couponCode = applied coupon; couponMessage = why a requested coupon was not applied. */
    public record CartResponse(List<CartItemResponse> items, int itemCount, String currency,
                               BigDecimal subtotal, BigDecimal discount, BigDecimal total,
                               String couponCode, String couponMessage) {
    }
}
