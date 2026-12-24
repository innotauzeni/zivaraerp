package com.elearning.payment.gateway;

import com.elearning.order.entity.CourseOrder;
import com.elearning.order.entity.OrderStatus;
import com.elearning.payment.PaymentMethod;
import com.elearning.payment.PaymentProvider;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/** Plugs the admin-configured gateways into the existing checkout (PaymentMethod.GATEWAY). */
@Slf4j
@Component
@RequiredArgsConstructor
public class GatewayPaymentProvider implements PaymentProvider {
    private final PaymentGatewayRepository gateways;
    private final GatewayContexts contexts;

    @Override
    public boolean supports(PaymentMethod method) {
        return method == PaymentMethod.GATEWAY;
    }

    @Override
    public Initiation initiate(CourseOrder order, String phone, String payerEmail) {
        PaymentGateway g = gatewayOf(order);
        try {
            return contexts.driver(g).initiate(contexts.ctx(g), order, phone, payerEmail);
        } catch (GatewayDriver.GatewayException e) {
            log.warn("Gateway {} could not start order {}: {}", g.getCode(), order.getReference(), e.getMessage());
            return Initiation.failed(e.getMessage());
        } catch (RuntimeException e) {
            log.error("Gateway {} failed for order {}", g.getCode(), order.getReference(), e);
            return Initiation.failed(g.getName() + " is not available right now. Please try another payment method.");
        }
    }

    @Override
    public PollResult poll(CourseOrder order) {
        PaymentGateway g = gatewayOf(order);
        try {
            return contexts.driver(g).poll(contexts.ctx(g), order);
        } catch (RuntimeException e) {
            log.warn("Gateway {} status check for {} failed: {}", g.getCode(), order.getReference(), e.getMessage());
            return new PollResult(OrderStatus.PENDING, null, null);
        }
    }

    private PaymentGateway gatewayOf(CourseOrder order) {
        if (order.getGateway() == null) throw new GatewayDriver.GatewayException("Order has no payment gateway");
        return gateways.findById(order.getGateway().getId())
                .orElseThrow(() -> new GatewayDriver.GatewayException("Payment gateway no longer exists"));
    }
}
