package com.elearning.order.service;

import com.elearning.cart.entity.CartItem;
import com.elearning.cart.repository.CartItemRepository;
import com.elearning.cart.service.PurchaseRules;
import com.elearning.common.exception.ResourceNotFoundException;
import com.elearning.common.security.CurrentUser;
import com.elearning.course.entity.Course;
import com.elearning.course.repository.CourseRepository;
import com.elearning.earnings.service.EarningsService;
import com.elearning.enrollment.entity.EnrollmentSource;
import com.elearning.enrollment.repository.EnrollmentRepository;
import com.elearning.order.dto.OrderDtos.CheckoutRequest;
import com.elearning.order.dto.OrderDtos.OrderResponse;
import com.elearning.order.entity.CourseOrder;
import com.elearning.order.entity.OrderItem;
import com.elearning.order.entity.OrderKind;
import com.elearning.order.entity.OrderStatus;
import com.elearning.order.repository.OrderRepository;
import com.elearning.payment.PaymentMethod;
import com.elearning.payment.PaymentProperties;
import com.elearning.payment.PaymentProvider;
import com.elearning.payment.PaymentProvider.Initiation;
import com.elearning.payment.PaymentProvider.PollResult;
import com.elearning.payment.PaynowProvider;
import com.elearning.rbac.entity.PermissionNames;
import com.elearning.user.entity.User;
import com.elearning.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.security.SecureRandom;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class OrderService {
    private static final Logger log = LoggerFactory.getLogger(OrderService.class);
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final String REF_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";

    private final com.elearning.integration.webhook.Webhooks webhooks;
    private final OrderRepository orderRepository;
    private final CartItemRepository cartRepository;
    private final CourseRepository courseRepository;
    private final EnrollmentRepository enrollmentRepository;
    private final UserRepository userRepository;
    private final PurchaseRules purchaseRules;
    private final List<PaymentProvider> providers;
    private final PaynowProvider paynow;
    private final OrderFulfillmentService fulfillment;
    private final PricingService pricingService;
    private final EarningsService earningsService;
    private final PaymentProperties props;
    private final com.elearning.payment.gateway.PaymentGatewayRepository gatewayRepository;
    private final com.elearning.organization.service.OrgSeatService seatService;
    private final com.elearning.organization.service.OrgSubscriptionService subscriptionService;

    /** Personal purchase: cart or "buy now". */
    @Transactional
    /** The platform currency (prices of courses and coin packs). */
    public String currency() {
        return props.currency();
    }

    public OrderResponse checkout(String email, CheckoutRequest request) {
        User buyer = userRepository.findByEmail(email).orElseThrow(() -> new ResourceNotFoundException("User not found"));
        if (request.method() == PaymentMethod.INVOICE) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invoices are only available for organisation purchases");
        }
        List<Course> courses = coursesToBuy(buyer, request.courseIds());
        courses.forEach(c -> purchaseRules.requirePurchasable(buyer, c));
        PricingService.Quote quote = pricingService.quote(courses, request.couponCode());
        if (quote.couponError() != null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, quote.couponError());
        }
        CourseOrder order = newOrder(buyer, OrderKind.COURSES, request.method(), quote);
        attachGateway(order, request.gatewayId(), false);
        return placeOrder(order, request.phone());
    }

    /** Builds an unsaved order with one item per quoted line. */
    public CourseOrder newOrder(User buyer, OrderKind kind, PaymentMethod method, PricingService.Quote quote) {
        CourseOrder order = new CourseOrder();
        order.setUser(buyer);
        order.setKind(kind);
        order.setMethod(method);
        order.setSubtotal(quote.subtotal());
        order.setDiscountTotal(quote.discount());
        order.setCouponCode(quote.couponCode());
        order.setTotal(quote.total());
        for (PricingService.Line line : quote.lines()) {
            OrderItem item = new OrderItem();
            item.setOrder(order);
            item.setCourse(line.course());
            item.setCourseTitle(line.course().getTitle());
            item.setInstructor(line.course().getInstructor());
            item.setQuantity(line.quantity());
            item.setListPrice(line.listPrice());
            item.setDiscount(line.discount());
            item.setPrice(line.price());
            order.getItems().add(item);
        }
        return order;
    }

    /**
     * Shared by personal and organisation checkout: validates the payment method, saves the order and
     * starts the payment (nothing to pay -> fulfilled now; INVOICE -> waits for an admin to confirm the transfer).
     */
    @Transactional
    public OrderResponse placeOrder(CourseOrder order, String phone) {
        PaymentMethod method = order.getMethod();
        boolean free = order.getTotal().signum() == 0;
        PaymentProvider provider = null;
        if (!free && method != PaymentMethod.INVOICE) {
            provider = providers.stream().filter(p -> p.supports(method)).findFirst()
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST,
                            "Payment method " + method + " is not available"));
            boolean needsPhone = method.isMobile() || (method == PaymentMethod.GATEWAY && order.getGateway() != null && order.getGateway().isRequiresPhone());
            if (needsPhone && (phone == null || phone.isBlank())) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A mobile number is required for "
                        + (order.getGateway() != null ? order.getGateway().getName() : method));
            }
        }
        order.setReference(newReference());
        order.setCurrency(props.currency());
        order.setPhone(method.isMobile() || method == PaymentMethod.GATEWAY ? (phone == null || phone.isBlank() ? null : phone.trim()) : null);
        orderRepository.saveAndFlush(order);
        webhooks.publish(com.elearning.integration.webhook.WebhookEvent.OrderCreated, order.getReference(), order.getOrganization() == null ? null : order.getOrganization().getId(),
                OrderResponse.from(order));

        if (free) {
            fulfillment.apply(order.getId(), OrderStatus.PAID,
                    order.getCouponCode() != null ? "COUPON-" + order.getCouponCode() : "FREE", BigDecimal.ZERO);
            return OrderResponse.from(order);
        }
        if (method == PaymentMethod.INVOICE) {
            order.setInstructions("Pay " + order.getTotal().toPlainString() + " " + order.getCurrency()
                    + " by bank transfer quoting reference " + order.getReference()
                    + ". Access is activated once the payment is confirmed.");
            return OrderResponse.from(order);
        }

        Initiation result = provider.initiate(order, phone, order.getUser().getEmail());
        order.setRedirectUrl(result.redirectUrl());
        order.setInstructions(result.instructions());
        order.setPollUrl(result.pollUrl());
        order.setProviderReference(result.providerReference());
        if (result.status() == OrderStatus.FAILED) {
            order.setStatus(OrderStatus.FAILED);
            order.setFailureReason(result.error());
        } else if (result.status() == OrderStatus.PAID) {
            orderRepository.flush();
            fulfillment.apply(order.getId(), OrderStatus.PAID, result.providerReference(), order.getTotal());
        }
        return OrderResponse.from(order);
    }

    /** Platform admin confirms an invoice was paid (bank transfer received). */
    @Transactional
    public OrderResponse confirmInvoice(String reference, String note) {
        CourseOrder order = findDetailed(reference);
        if (order.getMethod() != PaymentMethod.INVOICE || order.getStatus() != OrderStatus.PENDING) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Only pending invoice orders can be confirmed");
        }
        fulfillment.apply(order.getId(), OrderStatus.PAID,
                note == null || note.isBlank() ? "INVOICE" : note.trim(), order.getTotal());
        return OrderResponse.from(orderRepository.findDetailedByReference(reference).orElseThrow());
    }

    @Transactional(readOnly = true)
    public List<OrderResponse> myOrders(String email) {
        return orderRepository.findMine(email).stream().map(OrderResponse::from).toList();
    }

    /** Owner (or orders.view). Pending orders are re-checked with the provider first. */
    public OrderResponse get(String reference, String email) {
        CourseOrder order = findDetailed(reference);
        if (!order.getUser().getEmail().equals(email) && !CurrentUser.hasAuthority(PermissionNames.ORDERS_VIEW)) {
            throw new ResourceNotFoundException("Order not found");
        }
        if (order.getStatus() == OrderStatus.PENDING) {
            refresh(order);
            order = findDetailed(reference);
        }
        return OrderResponse.from(order);
    }

    /** Paynow result-URL callback: verify the signature, then confirm by polling Paynow (never trust the callback alone). */
    public void handlePaynowCallback(Map<String, String> fields) {
        if (!paynow.isValidCallback(fields)) {
            log.warn("Rejected Paynow callback with invalid hash for reference {}", fields.get("reference"));
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid signature");
        }
        String reference = fields.get("reference");
        CourseOrder order = orderRepository.findDetailedByReference(reference).orElse(null);
        if (order == null) {
            log.warn("Paynow callback for unknown order {}", reference);
            return;
        }
        if (order.getStatus() == OrderStatus.PENDING) {
            refresh(order);
        }
    }

    @Transactional(readOnly = true)
    public Page<OrderResponse> all(OrderStatus status, Pageable pageable) {
        Page<CourseOrder> page = status == null
                ? orderRepository.findAllByOrderByCreatedAtDesc(pageable)
                : orderRepository.findByStatusOrderByCreatedAtDesc(status, pageable);
        return page.map(OrderResponse::from);
    }

    /**
     * Marks a paid order refunded and removes the purchased enrollments. Paynow has no refund API,
     * so the money itself must be returned from the Paynow merchant dashboard.
     */
    @Transactional
    public OrderResponse refund(String reference) {
        CourseOrder order = orderRepository.findByIdForUpdate(findDetailed(reference).getId()).orElseThrow();
        if (order.getStatus() != OrderStatus.PAID) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Only paid orders can be refunded");
        }
        order.setStatus(OrderStatus.REFUNDED);
        order.setRefundedAt(LocalDateTime.now());
        switch (order.getKind()) {
            case SEATS -> order.getItems().forEach(i -> {
                if (i.getCourse() != null) seatService.removeSeats(order.getOrganization(), i.getCourse(), i.getQuantity());
            });
            case SUBSCRIPTION -> subscriptionService.cancel(order.getSubscription());
            default -> order.getItems().forEach(i -> {
                if (i.getCourse() == null) return;
                enrollmentRepository.findByUserEmailAndCourseId(order.getUser().getEmail(), i.getCourse().getId())
                        .filter(e -> e.getSource() == EnrollmentSource.PURCHASE)
                        .ifPresent(enrollmentRepository::delete);
            });
        }
        earningsService.reverseSale(order);
        OrderResponse out = OrderResponse.from(order);
        webhooks.publish(com.elearning.integration.webhook.WebhookEvent.OrderRefunded, order.getReference(), out.organizationId(), out);
        return out;
    }

    // ---------- helpers ----------

    /**
     * Sets the gateway for GATEWAY orders after checking it is enabled, offered to this kind of buyer and supports the currency.
     */
    public void attachGateway(CourseOrder order, Long gatewayId, boolean organization) {
        if (order.getMethod() != PaymentMethod.GATEWAY) return;
        if (gatewayId == null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choose a payment gateway");
        com.elearning.payment.gateway.PaymentGateway g = gatewayRepository.findById(gatewayId)
                .filter(com.elearning.payment.gateway.PaymentGateway::isEnabled)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "That payment option is not available"));
        var audience = g.getAvailableFor();
        if ((organization && audience == com.elearning.payment.gateway.PaymentGateway.Audience.PERSONAL)
                || (!organization && audience == com.elearning.payment.gateway.PaymentGateway.Audience.ORGANIZATION)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, g.getName() + " is not available for this purchase");
        }
        if (!g.supportsCurrency(props.currency())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, g.getName() + " does not accept " + props.currency());
        }
        order.setGateway(g);
    }

    /**
     * A gateway told us something changed. Trusted outcomes (verified webhook without a status API) are applied
     * directly; otherwise we ask the gateway for the status, so a forged webhook cannot mark an order paid.
     */
    @Transactional
    public void onGatewayNotification(Long gatewayId, String orderReference, String providerReference,
                                      OrderStatus trustedStatus, java.math.BigDecimal amount) {
        onGatewayNotification(gatewayId, orderReference, providerReference, trustedStatus, amount, null);
    }

    /** @param reason failure message to show the buyer (when trustedStatus is FAILED/CANCELLED) */
    @Transactional
    public void onGatewayNotification(Long gatewayId, String orderReference, String providerReference,
                                      OrderStatus trustedStatus, java.math.BigDecimal amount, String reason) {
        CourseOrder order = null;
        if (orderReference != null) order = orderRepository.findDetailedByReference(orderReference).orElse(null);
        if (order == null && providerReference != null) {
            order = orderRepository.findByGatewayIdAndProviderReference(gatewayId, providerReference).orElse(null);
        }
        if (order == null || order.getGateway() == null || !order.getGateway().getId().equals(gatewayId)) {
            log.info("Gateway {} notification for unknown order (ref={}, provider={})", gatewayId, orderReference, providerReference);
            return;
        }
        if (order.getStatus() != OrderStatus.PENDING) return;
        if (trustedStatus != null) {
            fulfillment.apply(order.getId(), trustedStatus, providerReference, amount);
            if (reason != null && trustedStatus != OrderStatus.PAID) {
                orderRepository.findById(order.getId()).ifPresent(o -> { if (o.getStatus() != OrderStatus.PAID) o.setFailureReason(reason.length() > 250 ? reason.substring(0, 250) : reason); });
            }
        } else {
            refresh(order);
        }
    }

    private void refresh(CourseOrder order) {
        PaymentProvider provider = providers.stream().filter(p -> p.supports(order.getMethod())).findFirst().orElse(null);
        if (provider == null) return;
        try {
            PollResult result = provider.poll(order);
            fulfillment.apply(order.getId(), result.status(), result.providerReference(), result.amount());
        } catch (ResponseStatusException e) {
            log.warn("Could not refresh order {}: {}", order.getReference(), e.getReason());
        }
    }

    private List<Course> coursesToBuy(User buyer, List<Long> courseIds) {
        if (courseIds != null && !courseIds.isEmpty()) {
            LinkedHashSet<Long> ids = new LinkedHashSet<>(courseIds);
            List<Course> courses = courseRepository.findAllById(ids);
            if (courses.size() != ids.size()) {
                throw new ResourceNotFoundException("Course not found");
            }
            return courses;
        }
        List<Course> fromCart = cartRepository.findByUserId(buyer.getId()).stream().map(CartItem::getCourse).toList();
        if (fromCart.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Your cart is empty");
        }
        return fromCart;
    }

    private CourseOrder findDetailed(String reference) {
        return orderRepository.findDetailedByReference(reference)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found"));
    }

    private String newReference() {
        String date = LocalDate.now().format(DateTimeFormatter.BASIC_ISO_DATE);
        String ref;
        do {
            StringBuilder sb = new StringBuilder("EL-").append(date).append('-');
            for (int i = 0; i < 6; i++) sb.append(REF_CHARS.charAt(RANDOM.nextInt(REF_CHARS.length())));
            ref = sb.toString();
        } while (orderRepository.existsByReference(ref));
        return ref;
    }
}
