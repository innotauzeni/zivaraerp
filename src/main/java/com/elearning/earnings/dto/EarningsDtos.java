package com.elearning.earnings.dto;

import com.elearning.earnings.entity.EarningStatus;
import com.elearning.earnings.entity.EarningType;
import com.elearning.earnings.entity.InstructorEarning;
import com.elearning.earnings.entity.Payout;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public final class EarningsDtos {
    private EarningsDtos() {
    }

    /** One point of a monthly series (month = yyyy-MM). */
    public record MonthlyPoint(String month, BigDecimal gross, BigDecimal platformFee, BigDecimal net) {
    }

    public record CourseEarnings(Long courseId, String title, long sales, BigDecimal net) {
    }

    public record EarningsSummary(
            String currency, int sharePercent, BigDecimal lifetimeNet, BigDecimal availableBalance,
            BigDecimal paidOut, long salesCount, List<MonthlyPoint> monthly, List<CourseEarnings> byCourse
    ) {
    }

    public record EarningResponse(Long id, String courseTitle, EarningType type, BigDecimal gross,
                                  BigDecimal platformFee, BigDecimal net, EarningStatus status,
                                  String orderReference, LocalDateTime createdAt) {
        public static EarningResponse from(InstructorEarning e) {
            return new EarningResponse(e.getId(), e.getCourseTitle(), e.getType(), e.getGross(), e.getPlatformFee(),
                    e.getNet(), e.getStatus(), e.getOrderItem().getOrder().getReference(), e.getCreatedAt());
        }
    }

    public record InstructorBalance(Long instructorId, String fullName, String email,
                                    BigDecimal availableBalance, BigDecimal lifetimeNet, BigDecimal paidOut) {
    }

    public record PayoutRequest(@NotNull Long instructorId, @Size(max = 100) String reference,
                                @Size(max = 255) String note) {
    }

    public record PayoutResponse(Long id, Long instructorId, String instructorName, BigDecimal amount,
                                 String currency, String reference, String note, LocalDateTime createdAt) {
        public static PayoutResponse from(Payout p) {
            return new PayoutResponse(p.getId(), p.getInstructor().getId(), p.getInstructor().getFullName(),
                    p.getAmount(), p.getCurrency(), p.getReference(), p.getNote(), p.getCreatedAt());
        }
    }
}
