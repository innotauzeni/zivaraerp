package com.elearning.payment;

import com.elearning.order.entity.CourseOrder;
import com.elearning.order.entity.OrderStatus;

import java.math.BigDecimal;

public interface PaymentProvider {

    boolean supports(PaymentMethod method);

    /** Starts the payment with the provider. Must not throw for a declined payment; return FAILED instead. */
    Initiation initiate(CourseOrder order, String phone, String payerEmail);

    /** Asks the provider for the current status of the order's payment. */
    PollResult poll(CourseOrder order);

    /**
     * @param redirectUrl  page to send the buyer to (web checkout)
     * @param instructions text to show the buyer (mobile prompt / InnBucks code)
     */
    record Initiation(OrderStatus status, String redirectUrl, String instructions, String pollUrl,
                      String providerReference, String error) {
        public static Initiation failed(String error) {
            return new Initiation(OrderStatus.FAILED, null, null, null, null, error);
        }
    }

    /** {@code amount} = amount the provider says was paid (null if unknown). */
    record PollResult(OrderStatus status, String providerReference, BigDecimal amount) {
    }
}
