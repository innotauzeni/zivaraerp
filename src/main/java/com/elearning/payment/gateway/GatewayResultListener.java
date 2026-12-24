package com.elearning.payment.gateway;

import com.elearning.order.entity.OrderStatus;
import com.elearning.order.service.OrderService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;

/**
 * Applies results that a driver obtained directly from the gateway (server-to-server, e.g. the iVeri EcoCash
 * debit reply). Drivers publish an event instead of calling OrderService, which keeps the dependency graph acyclic.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class GatewayResultListener {
    private final OrderService orderService;

    /** @param reason shown to the buyer when the payment failed */
    public record GatewayResult(Long gatewayId, String orderReference, String providerReference, OrderStatus status,
                                BigDecimal amount, String reason) {
    }

    @EventListener
    public void on(GatewayResult r) {
        try {
            orderService.onGatewayNotification(r.gatewayId(), r.orderReference(), r.providerReference(), r.status(), r.amount(), r.reason());
        } catch (RuntimeException e) {
            log.error("Could not apply gateway result for order {}: {}", r.orderReference(), e.getMessage(), e);
        }
    }
}
