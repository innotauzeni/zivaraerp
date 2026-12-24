package com.elearning.payment;

import com.elearning.order.entity.CourseOrder;
import com.elearning.order.entity.OrderStatus;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.UUID;

/**
 * Pays instantly, for local development and demos. Never enable in production:
 * it lets anyone buy any course for free.
 */
@Component
@ConditionalOnProperty(prefix = "app.payments", name = "test-provider-enabled", havingValue = "true")
public class TestPaymentProvider implements PaymentProvider {

    @Override
    public boolean supports(PaymentMethod method) {
        return method == PaymentMethod.TEST;
    }

    @Override
    public Initiation initiate(CourseOrder order, String phone, String payerEmail) {
        return new Initiation(OrderStatus.PAID, null, "Test payment approved", null,
                "TEST-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase(), null);
    }

    @Override
    public PollResult poll(CourseOrder order) {
        return new PollResult(order.getStatus(), order.getProviderReference(), order.getTotal());
    }
}
