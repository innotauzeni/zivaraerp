package com.elearning.order.service;

import com.elearning.coupon.entity.Coupon;
import com.elearning.coupon.entity.DiscountType;
import com.elearning.coupon.repository.CouponRepository;
import com.elearning.coupon.service.CouponService;
import com.elearning.course.entity.Course;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/** The single place prices and coupon discounts are calculated (used by the cart preview and by checkout). */
@Service
@RequiredArgsConstructor
public class PricingService {
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private final CouponRepository couponRepository;

    @org.springframework.beans.factory.annotation.Value("${app.organizations.volume-discounts:10:10,50:20,100:30}")
    private String volumeDiscounts;

    @org.springframework.beans.factory.annotation.Value("${app.organizations.catalog-seat-price:10.00}")
    private BigDecimal catalogSeatPrice;

    @org.springframework.beans.factory.annotation.Value("${app.organizations.category-seat-price:6.00}")
    private BigDecimal categorySeatPrice;

    /** Prices are line totals (quantity x unit price). */
    public record Line(Course course, int quantity, BigDecimal listPrice, BigDecimal discount, BigDecimal price) {
    }

    public record SeatRequest(Course course, int quantity) {
    }

    /**
     * @param couponCode  applied code (upper-case) or null
     * @param couponError why the requested coupon was not applied, or null
     */
    public record Quote(List<Line> lines, BigDecimal subtotal, BigDecimal discount, BigDecimal total,
                        String couponCode, String couponError) {
    }

    public Quote quote(List<Course> courses, String requestedCode) {
        Coupon coupon = null;
        String error = null;
        if (requestedCode != null && !requestedCode.isBlank()) {
            coupon = couponRepository.findByCode(CouponService.normalize(requestedCode)).orElse(null);
            if (coupon == null) {
                error = "Coupon not found";
            } else {
                error = coupon.unusableReason(LocalDateTime.now());
                if (error == null && courses.stream().noneMatch(coupon::appliesTo)) {
                    error = "Coupon does not apply to these courses";
                }
                if (error != null) coupon = null;
            }
        }

        List<Line> lines = new ArrayList<>();
        BigDecimal subtotal = BigDecimal.ZERO;
        BigDecimal discount = BigDecimal.ZERO;
        for (Course c : courses) {
            BigDecimal list = c.getPrice();
            BigDecimal off = coupon != null && coupon.appliesTo(c) ? discountFor(coupon, list) : BigDecimal.ZERO;
            lines.add(new Line(c, 1, list, off, list.subtract(off)));
            subtotal = subtotal.add(list);
            discount = discount.add(off);
        }
        return new Quote(lines, subtotal, discount, subtotal.subtract(discount),
                coupon == null ? null : coupon.getCode(), error);
    }

    /**
     * Organisation seat purchase: quantity x price with a volume discount per course line
     * (app.organizations.volume-discounts, e.g. "10:10,50:20,100:30" = 10% off from 10 seats ...).
     */
    public Quote quoteSeats(List<SeatRequest> requests) {
        List<Line> lines = new ArrayList<>();
        BigDecimal subtotal = BigDecimal.ZERO;
        BigDecimal discount = BigDecimal.ZERO;
        for (SeatRequest r : requests) {
            BigDecimal list = r.course().getPrice().multiply(BigDecimal.valueOf(r.quantity()));
            BigDecimal off = list.multiply(BigDecimal.valueOf(volumePercent(r.quantity())))
                    .divide(HUNDRED, 2, RoundingMode.HALF_UP);
            lines.add(new Line(r.course(), r.quantity(), list, off, list.subtract(off)));
            subtotal = subtotal.add(list);
            discount = discount.add(off);
        }
        return new Quote(lines, subtotal, discount, subtotal.subtract(discount), null, null);
    }

    /** Volume discount percent for a seat quantity. */
    public int volumePercent(int quantity) {
        int pct = 0;
        for (String tier : volumeDiscounts.split(",")) {
            String[] p = tier.trim().split(":");
            if (p.length == 2 && quantity >= Integer.parseInt(p[0].trim())) pct = Math.max(pct, Integer.parseInt(p[1].trim()));
        }
        return pct;
    }

    /** Subscription price: per seat per month; yearly is charged as 10 months (2 months free). */
    public BigDecimal subscriptionPrice(int seats, com.elearning.organization.entity.BillingPeriod period, boolean wholeCatalog) {
        BigDecimal perSeat = wholeCatalog ? catalogSeatPrice : categorySeatPrice;
        int months = period == com.elearning.organization.entity.BillingPeriod.YEARLY ? 10 : 1;
        return perSeat.multiply(BigDecimal.valueOf((long) seats * months)).setScale(2, RoundingMode.HALF_UP);
    }

    private static BigDecimal discountFor(Coupon coupon, BigDecimal price) {
        BigDecimal off = coupon.getDiscountType() == DiscountType.PERCENT
                ? price.multiply(coupon.getDiscountValue()).divide(HUNDRED, 2, RoundingMode.HALF_UP)
                : coupon.getDiscountValue();
        return off.min(price).setScale(2, RoundingMode.HALF_UP);
    }
}
