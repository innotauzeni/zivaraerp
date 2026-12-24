package com.elearning.organization.service;

import com.elearning.category.entity.Category;
import com.elearning.category.service.CategoryService;
import com.elearning.course.entity.Course;
import com.elearning.course.entity.CourseStatus;
import com.elearning.course.service.CourseService;
import com.elearning.order.dto.OrderDtos.OrderResponse;
import com.elearning.order.entity.CourseOrder;
import com.elearning.order.entity.OrderItem;
import com.elearning.order.entity.OrderKind;
import com.elearning.order.repository.OrderRepository;
import com.elearning.order.service.OrderService;
import com.elearning.order.service.PricingService;
import com.elearning.organization.dto.OrgDtos.*;
import com.elearning.organization.entity.BillingPeriod;
import com.elearning.organization.entity.OrgSubscription;
import com.elearning.organization.entity.Organization;
import com.elearning.organization.entity.SubscriptionStatus;
import com.elearning.organization.repository.OrgSubscriptionRepository;
import com.elearning.payment.PaymentProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Organisation purchases (seats or a subscription) on top of the normal order + payment flow. */
@Service
@RequiredArgsConstructor
public class OrgCheckoutService {
    private final OrgGuard guard;
    private final PricingService pricingService;
    private final OrderService orderService;
    private final OrderRepository orderRepository;
    private final CourseService courseService;
    private final CategoryService categoryService;
    private final OrgSubscriptionRepository subscriptionRepository;
    private final PaymentProperties paymentProperties;

    @Transactional(readOnly = true)
    public OrgQuote quote(Long orgId, String email, OrgPurchaseRequest r) {
        guard.requireAdmin(orgId, email);
        return r.kind() == PurchaseKind.SEATS ? seatQuote(r) : subscriptionQuote(r);
    }

    @Transactional
    public OrderResponse checkout(Long orgId, String email, OrgPurchaseRequest r) {
        Organization org = guard.requireAdmin(orgId, email);
        if (r.method() == null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choose a payment method");

        CourseOrder order;
        if (r.kind() == PurchaseKind.SEATS) {
            order = orderService.newOrder(guard.user(email), OrderKind.SEATS, r.method(), pricingService.quoteSeats(seatRequests(r)));
        } else {
            BillingPeriod period = requirePeriod(r);
            Category category = r.categoryId() == null ? null : categoryService.find(r.categoryId());
            BigDecimal amount = pricingService.subscriptionPrice(r.seats(), period, category == null);

            OrgSubscription sub = new OrgSubscription();
            sub.setOrganization(org);
            sub.setCategory(category);
            sub.setSeats(r.seats());
            sub.setPeriod(period);
            sub.setAmount(amount);
            sub.setStatus(SubscriptionStatus.PENDING);
            subscriptionRepository.save(sub);

            PricingService.Quote empty = new PricingService.Quote(List.of(), amount, BigDecimal.ZERO, amount, null, null);
            order = orderService.newOrder(guard.user(email), OrderKind.SUBSCRIPTION, r.method(), empty);
            order.setSubscription(sub);
            OrderItem item = new OrderItem();
            item.setOrder(order);
            item.setCourseTitle(subscriptionTitle(category, r.seats(), period));
            item.setQuantity(r.seats());
            item.setListPrice(amount);
            item.setDiscount(BigDecimal.ZERO);
            item.setPrice(amount);
            order.getItems().add(item);
        }
        order.setOrganization(org);
        orderService.attachGateway(order, r.gatewayId(), true);
        return orderService.placeOrder(order, r.phone());
    }

    @Transactional(readOnly = true)
    public List<OrderResponse> orders(Long orgId, String email) {
        guard.requireAdmin(orgId, email);
        return orderRepository.findByOrganization(orgId).stream().map(OrderResponse::from).toList();
    }

    // ---------- helpers ----------

    private OrgQuote seatQuote(OrgPurchaseRequest r) {
        PricingService.Quote q = pricingService.quoteSeats(seatRequests(r));
        List<QuoteLine> lines = q.lines().stream()
                .map(l -> new QuoteLine(l.course().getId(), l.course().getTitle(), l.quantity(), l.listPrice(), l.discount(),
                        l.price(), pricingService.volumePercent(l.quantity())))
                .toList();
        int seats = lines.stream().mapToInt(QuoteLine::quantity).sum();
        return new OrgQuote(PurchaseKind.SEATS, seats + " seat(s) across " + lines.size() + " course(s)", lines,
                paymentProperties.currency(), q.subtotal(), q.discount(), q.total());
    }

    private OrgQuote subscriptionQuote(OrgPurchaseRequest r) {
        BillingPeriod period = requirePeriod(r);
        Category category = r.categoryId() == null ? null : categoryService.find(r.categoryId());
        BigDecimal amount = pricingService.subscriptionPrice(r.seats(), period, category == null);
        String title = subscriptionTitle(category, r.seats(), period);
        return new OrgQuote(PurchaseKind.SUBSCRIPTION, title,
                List.of(new QuoteLine(null, title, r.seats(), amount, BigDecimal.ZERO, amount, 0)),
                paymentProperties.currency(), amount, BigDecimal.ZERO, amount);
    }

    /** Merges duplicate course lines; only published paid courses can be bought as seats. */
    private List<PricingService.SeatRequest> seatRequests(OrgPurchaseRequest r) {
        if (r.items() == null || r.items().isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Add at least one course");
        }
        Map<Long, Integer> qty = new LinkedHashMap<>();
        r.items().forEach(i -> qty.merge(i.courseId(), i.quantity(), Integer::sum));
        return qty.entrySet().stream().map(e -> {
            Course c = courseService.find(e.getKey());
            if (c.getStatus() != CourseStatus.PUBLISHED || c.getPrice().signum() <= 0) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "'" + c.getTitle() + "' can't be bought as seats");
            }
            return new PricingService.SeatRequest(c, e.getValue());
        }).toList();
    }

    private static BillingPeriod requirePeriod(OrgPurchaseRequest r) {
        if (r.seats() == null || r.period() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choose the number of seats and a billing period");
        }
        return r.period();
    }

    private static String subscriptionTitle(Category category, int seats, BillingPeriod period) {
        return (category == null ? "Whole catalog" : category.getName()) + " subscription · " + seats + " seat(s) · "
                + (period == BillingPeriod.YEARLY ? "1 year" : "1 month");
    }
}
