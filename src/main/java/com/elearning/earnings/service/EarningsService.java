package com.elearning.earnings.service;

import com.elearning.common.exception.ResourceNotFoundException;
import com.elearning.earnings.dto.EarningsDtos.*;
import com.elearning.earnings.entity.EarningStatus;
import com.elearning.earnings.entity.EarningType;
import com.elearning.earnings.entity.InstructorEarning;
import com.elearning.earnings.entity.Payout;
import com.elearning.earnings.repository.InstructorEarningRepository;
import com.elearning.earnings.repository.PayoutRepository;
import com.elearning.order.entity.CourseOrder;
import com.elearning.order.entity.OrderItem;
import com.elearning.payment.PaymentProperties;
import com.elearning.user.entity.User;
import com.elearning.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.*;

@Service
@RequiredArgsConstructor
public class EarningsService {
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private final com.elearning.integration.webhook.Webhooks webhooks;
    private final InstructorEarningRepository earningRepository;
    private final PayoutRepository payoutRepository;
    private final UserRepository userRepository;
    private final PaymentProperties paymentProperties;
    private final com.elearning.notification.service.NotificationService notifications;

    /** Instructor's share of each sale in percent; the rest is the platform fee. */
    @Value("${app.earnings.instructor-share-percent:70}")
    private int sharePercent;

    // ---------- called by order fulfilment / refunds ----------

    @Transactional
    public void recordSale(CourseOrder order) {
        for (OrderItem item : order.getItems()) {
            if (item.getInstructor() == null || item.getPrice().signum() <= 0) continue;
            if (earningRepository.findByOrderItemIdAndType(item.getId(), EarningType.SALE).isPresent()) continue;
            BigDecimal gross = item.getPrice();
            BigDecimal fee = gross.multiply(BigDecimal.valueOf(100L - sharePercent)).divide(HUNDRED, 2, RoundingMode.HALF_UP);
            InstructorEarning e = new InstructorEarning();
            e.setInstructor(item.getInstructor());
            e.setOrderItem(item);
            e.setCourse(item.getCourse());
            e.setCourseTitle(item.getCourseTitle());
            e.setType(EarningType.SALE);
            e.setGross(gross);
            e.setPlatformFee(fee);
            e.setNet(gross.subtract(fee));
            e.setStatus(EarningStatus.AVAILABLE);
            earningRepository.save(e);
        }
    }

    /** Unpaid earnings are reversed; already paid-out ones get a negative adjustment deducted from the next payout. */
    @Transactional
    public void reverseSale(CourseOrder order) {
        for (OrderItem item : order.getItems()) {
            earningRepository.findByOrderItemIdAndType(item.getId(), EarningType.SALE).ifPresent(sale -> {
                if (sale.getStatus() == EarningStatus.AVAILABLE) {
                    sale.setStatus(EarningStatus.REVERSED);
                } else if (sale.getStatus() == EarningStatus.PAID_OUT
                        && earningRepository.findByOrderItemIdAndType(item.getId(), EarningType.REFUND_ADJUSTMENT).isEmpty()) {
                    InstructorEarning adj = new InstructorEarning();
                    adj.setInstructor(sale.getInstructor());
                    adj.setOrderItem(item);
                    adj.setCourse(sale.getCourse());
                    adj.setCourseTitle(sale.getCourseTitle());
                    adj.setType(EarningType.REFUND_ADJUSTMENT);
                    adj.setGross(sale.getGross().negate());
                    adj.setPlatformFee(sale.getPlatformFee().negate());
                    adj.setNet(sale.getNet().negate());
                    adj.setStatus(EarningStatus.AVAILABLE);
                    earningRepository.save(adj);
                }
            });
        }
    }

    // ---------- instructor ----------

    @Transactional(readOnly = true)
    public EarningsSummary summary(String email) {
        return summary(user(email).getId());
    }

    @Transactional(readOnly = true)
    public EarningsSummary summary(Long instructorId) {
        List<CourseEarnings> byCourse = earningRepository.byCourse(instructorId).stream()
                .map(r -> new CourseEarnings((Long) r[0], (String) r[1], ((Number) r[2]).longValue(), (BigDecimal) r[3]))
                .toList();
        return new EarningsSummary(paymentProperties.currency(), sharePercent,
                earningRepository.sumLifetimeNet(instructorId),
                earningRepository.sumNetByStatus(instructorId, EarningStatus.AVAILABLE),
                payoutRepository.sumByInstructor(instructorId),
                earningRepository.countSales(instructorId),
                monthly(instructorId, 12), byCourse);
    }

    @Transactional(readOnly = true)
    public Page<EarningResponse> list(String email, Pageable pageable) {
        return earningRepository.findByInstructorIdOrderByCreatedAtDesc(user(email).getId(), pageable)
                .map(EarningResponse::from);
    }

    @Transactional(readOnly = true)
    public List<PayoutResponse> myPayouts(String email) {
        return payoutRepository.findByInstructorIdOrderByCreatedAtDesc(user(email).getId()).stream()
                .map(PayoutResponse::from).toList();
    }

    // ---------- admin ----------

    @Transactional(readOnly = true)
    public List<InstructorBalance> balances() {
        return earningRepository.balancesByInstructor().stream()
                .map(r -> new InstructorBalance((Long) r[0], (String) r[1], (String) r[2],
                        (BigDecimal) r[3], (BigDecimal) r[4], payoutRepository.sumByInstructor((Long) r[0])))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<PayoutResponse> allPayouts() {
        return payoutRepository.findAllByOrderByCreatedAtDesc().stream().map(PayoutResponse::from).toList();
    }

    /** Settles every AVAILABLE earning of the instructor into one payout. */
    @Transactional
    public PayoutResponse createPayout(String adminEmail, PayoutRequest request) {
        User instructor = userRepository.findById(request.instructorId())
                .orElseThrow(() -> new ResourceNotFoundException("Instructor not found"));
        List<InstructorEarning> open = earningRepository.lockByInstructorAndStatus(instructor.getId(), EarningStatus.AVAILABLE);
        BigDecimal amount = open.stream().map(InstructorEarning::getNet).reduce(BigDecimal.ZERO, BigDecimal::add);
        if (amount.signum() <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Nothing to pay out for this instructor");
        }
        Payout payout = new Payout();
        payout.setInstructor(instructor);
        payout.setAmount(amount);
        payout.setCurrency(paymentProperties.currency());
        payout.setReference(request.reference());
        payout.setNote(request.note());
        payout.setCreatedBy(user(adminEmail));
        payoutRepository.save(payout);
        notifications.notify(instructor, com.elearning.notification.entity.NotificationType.PAYOUT, "Payout sent: " + payout.getCurrency() + " " + amount,
                request.reference() == null ? null : "Reference " + request.reference(), "/instructor/earnings");
        open.forEach(e -> {
            e.setStatus(EarningStatus.PAID_OUT);
            e.setPayout(payout);
        });
        PayoutResponse out = PayoutResponse.from(payout);
        webhooks.publish(com.elearning.integration.webhook.WebhookEvent.PayoutCreated, payout.getId(), null, out);
        return out;
    }

    // ---------- shared ----------

    /** Last {@code months} months including the current one, zero-filled; instructorId null = platform. */
    @Transactional(readOnly = true)
    public List<MonthlyPoint> monthly(Long instructorId, int months) {
        YearMonth current = YearMonth.now();
        YearMonth first = current.minusMonths(months - 1L);
        Map<String, MonthlyPoint> found = new HashMap<>();
        for (Object[] r : earningRepository.monthly(first.atDay(1).atStartOfDay(), instructorId)) {
            found.put((String) r[0], new MonthlyPoint((String) r[0], dec(r[1]), dec(r[2]), dec(r[3])));
        }
        List<MonthlyPoint> series = new ArrayList<>();
        for (YearMonth m = first; !m.isAfter(current); m = m.plusMonths(1)) {
            String key = m.toString();
            series.add(found.getOrDefault(key, new MonthlyPoint(key, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO)));
        }
        return series;
    }

    public int sharePercent() {
        return sharePercent;
    }

    private static BigDecimal dec(Object o) {
        return o == null ? BigDecimal.ZERO : new BigDecimal(o.toString()).setScale(2, RoundingMode.HALF_UP);
    }

    private User user(String email) {
        return userRepository.findByEmail(email).orElseThrow(() -> new ResourceNotFoundException("User not found"));
    }
}
